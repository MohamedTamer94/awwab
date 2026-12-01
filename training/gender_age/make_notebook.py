"""Builds train_gender_age.ipynb from the cells below (keeps the notebook reviewable as plain Python).

Run: python make_notebook.py
Version 3: a small student distilled from SigLIP (see docs/gender-v3-plan.md).
"""
import json
from pathlib import Path

CELLS = []


def md(text):
    CELLS.append({"cell_type": "markdown", "metadata": {}, "source": text.strip("\n")})


def code(text):
    CELLS.append({"cell_type": "code", "metadata": {}, "execution_count": None, "outputs": [], "source": text.strip("\n")})


md(r"""
# Awwab — person gender/age classifier (version 3: learning from SigLIP)

Trains a small model that labels a cropped person or face as **man, woman, boy, girl — or "other"** (not a person).
Awwab's browser uses it to blur people of the gender the user chose. Same interface as version 2
(224×224 input, ImageNet mean/std, five softmax outputs, ONNX), so the app's `ImageFilter.kt` / `PersonVote.kt`
keep working.

**Why version 3.** On real TV video, at a setting that shows at most 2% of women, version 2 still covers about half of
all men. SigLIP, a large open image–text model (Apache-2.0), covers about a fifth at the same safety, but it is far too
big for a phone. So here SigLIP is the **teacher**: it labels a large set of licence-clean person photos, and a small
**student** learns to copy its judgement (soft labels), together with the human labels where they exist.

**Steps:** download crops → teacher labels every crop → train up to three students (MobileNetV3-Small as today,
MobileNetV3-Large, EfficientNet-Lite0) → test report with the safety table → ONNX export (fp32, fp16, int8) → zip.

**Data (all allow use in an open-source app):**
- [FairFace](https://github.com/joojs/fairface) — faces with gender and age, CC BY 4.0. Ages 0–9 are children,
  **10–19 count as adults** (the safe side for blurring).
- [Open Images V7](https://storage.googleapis.com/openimages/web/index.html) — annotations CC BY 4.0, images CC BY 2.0:
  boxes labelled Man / Woman / Boy / Girl, **Person boxes with no gender** (often far away, from behind, partly
  hidden — exactly the hard cases; only the teacher labels these), Human face boxes, and animals / statues / dolls
  for "other".
- Teacher: SigLIP 2 base (Google, Apache-2.0). Students start from ImageNet weights: torchvision (BSD-3-Clause) and timm
  `tf_efficientnet_lite0` (Apache-2.0).

No explicit images are used anywhere. The video close-ups used to compare models on the developer's PC are never used
here.

**How to run on Kaggle:** Settings → Accelerator **GPU T4 ×2** (or one T4 / P100), Internet **on**, Persistence
**Files only**, then **Run All**. About 6–8 hours with all three students (see the Settings cell to do less).
At the end `awwab_gender_age.zip` is in the Output panel (/kaggle/working): download it and send it to Claude.
If the session stops, run it again: downloads, teacher labels and each student's epochs are picked up where they
stopped (with Persistence on).
""")

code(r"""
#@title 1. Setup
import os, sys, json, math, random, time, io, zipfile, concurrent.futures as cf, subprocess
subprocess.run([sys.executable, "-m", "pip", "install", "-q", "onnx", "onnxruntime", "onnxconverter-common",
                "datasets>=2.19", "timm>=1.0", "transformers>=4.49", "sentencepiece", "scikit-learn"], check=True)
import numpy as np, pandas as pd, torch
from collections import Counter
from PIL import Image, ImageDraw, ImageOps, ImageFilter
print("GPUs:", [torch.cuda.get_device_name(i) for i in range(torch.cuda.device_count())] or "NONE — turn on a GPU accelerator")
SEED = 7
random.seed(SEED); np.random.seed(SEED); torch.manual_seed(SEED)
KAGGLE = os.path.isdir("/kaggle/working")
OUT = "/kaggle/working" if KAGGLE else "/content"     # files to download end up here
DATA = f"{OUT}/data"                                  # in /kaggle/working so a re-run can pick up (≈9 GB)
os.makedirs(f"{DATA}/img", exist_ok=True)
LABELS = ["man", "woman", "boy", "girl", "other"]
""")

code(r"""
#@title 2. Settings
# --- Teacher (chosen on the developer's PC; see docs/gender-v3-plan.md) ---
TEACHER = "google/siglip2-base-patch16-224"
TEACHER_MODE = "blend"     # "zs" = zero-shot prompts, "head" = linear head on SigLIP features trained on the
                           # human labels below, "blend" = average of both (as good as "zs" on gender, best on children)
TEACHER_BATCH = 128

# --- Data (Open Images counts are crops; images with several people give up to 2) ---
OI_GENDER_PER_CLASS = 60000    # Man / Woman boxes (human gender label)
OI_KIDS_PER_CLASS = 15000      # Boy / Girl boxes (human gender; age left to the teacher: they include teenagers)
OI_PERSON = 120000             # Person boxes with no gender: teacher only
OI_FACE = 60000                # Human face boxes, cropped like the app's face crops (2.2 × the face): teacher only
OTHER_TRAIN = 30000            # animals, statues, dolls, toys
OI_TEST_PER_CLASS = 4000       # Man / Woman test boxes from Open Images' own validation split
OTHER_TEST = 3000
MIN_BOX_W, MIN_BOX_H = 0.04, 0.08   # skip tiny people (fractions of the image)

# --- Students ---
STUDENTS = ["mnv3_small", "mnv3_large", "effnet_lite0"]   # drop some to save time (≈1.2–2 h each on a T4)
EPOCHS = 12
SAMPLES_PER_EPOCH = 240000
BATCH = 192
IMG = 224
ALPHA_HUMAN = 0.4      # weight of the human label where there is one; the rest is the teacher's soft label
KD_T = 2.0             # distillation temperature
CHILD_KD_SHRINK = 0.5  # where no human gave an age, take only half of the teacher's "child" share (safe side:
                       # an adult woman taken for a girl would be shown to users who blur women)
""")

md("## Data")

code(r"""
#@title 3. FairFace faces → crops + manifest
from datasets import load_dataset

def pad_square(im, fill=(124, 116, 104)):
    w, h = im.size; s = max(w, h)
    out = Image.new("RGB", (s, s), fill); out.paste(im, ((s - w) // 2, (s - h) // 2)); return out

def save(im, name):
    # Stored as cut (longest side 256), not padded: the teacher sees the crop stretched to a square, which SigLIP
    # judges best (PC comparison); the students pad it to a square when loading, as the app does.
    im = im.convert("RGB"); w, h = im.size; k = 256 / max(w, h)
    im = im.resize((max(1, round(w * k)), max(1, round(h * k))), Image.BILINEAR)
    im.save(f"{DATA}/img/{name}.jpg", quality=90)
    return float(np.asarray(im.convert("L")).mean())     # brightness, for the "dark" hard subset

ROW = dict(name="", split="", source="", y=-1, g=-1, face=0, race=-1, occluded=0, truncated=0, small=0, dark=0)
def row(**k): r = dict(ROW); r.update(k); return r

if os.path.exists(f"{DATA}/ff.csv"):
    ff_rows = pd.read_csv(f"{DATA}/ff.csv").to_dict("records"); print("FairFace already done")
else:
    ff = load_dataset("HuggingFaceM4/FairFace", "1.25")
    ff_rows = []
    for split_name, dset in (("train", ff["train"]), ("test", ff["validation"])):
        for i, ex in enumerate(dset):
            split = "val" if split_name == "train" and i % 10 == 0 else split_name
            child, female = ex["age"] in (0, 1), ex["gender"] == 1      # ages '0-2', '3-9'; ['Male', 'Female']
            y = (3 if female else 2) if child else (1 if female else 0)
            name = f"ff_{split_name}_{i}"
            lum = save(ex["image"], name)
            ff_rows.append(row(name=name, split=split, source="ff", y=y, g=int(female), face=1, race=ex["race"],
                               dark=int(lum < 60)))
        print(split_name, "done")
    pd.DataFrame(ff_rows).to_csv(f"{DATA}/ff.csv", index=False)
print(Counter((r["split"], LABELS[r["y"]]) for r in ff_rows))
""")

code(r"""
#@title 4. Open Images → crops + manifest (each image downloaded once, all its picked boxes cut from it)
import urllib.request
classes = pd.read_csv("https://storage.googleapis.com/openimages/v5/class-descriptions-boxable.csv", names=["mid", "name"])
MID = {n: m for m, n in zip(classes["mid"], classes["name"])}
OTHER_NAMES = ["Dog", "Cat", "Horse", "Monkey", "Bear", "Teddy bear", "Doll", "Sculpture", "Bird", "Cattle",
               "Sheep", "Goat", "Lion", "Tiger", "Giraffe", "Elephant", "Toy", "Snowman", "Scarecrow", "Kangaroo"]
OTHER_MIDS = {MID[n] for n in OTHER_NAMES if n in MID}
GENDERED = {MID["Man"], MID["Woman"], MID["Boy"], MID["Girl"]}
TRAIN_CSV = "https://storage.googleapis.com/openimages/v6/oidv6-train-annotations-bbox.csv"
VAL_CSV = "https://storage.googleapis.com/openimages/v5/validation-annotations-bbox.csv"
COLS = ["ImageID", "LabelName", "XMin", "XMax", "YMin", "YMax", "IsOccluded", "IsTruncated", "IsGroupOf", "IsDepiction"]

def read_boxes(url):
    cache = f"{DATA}/{os.path.basename(url)}.parquet"
    if os.path.exists(cache): return pd.read_parquet(cache)
    keep = GENDERED | OTHER_MIDS | {MID["Person"], MID["Human face"]}
    parts = [c[c.LabelName.isin(keep) & (c.IsGroupOf == 0)] for c in pd.read_csv(url, usecols=COLS, chunksize=2_000_000)]
    b = pd.concat(parts); b.to_parquet(cache); return b

def pick(b, mids, n, per_image=2, depiction_ok=False, min_w=MIN_BOX_W, min_h=MIN_BOX_H):
    c = b[b.LabelName.isin(mids)]
    if not depiction_ok: c = c[c.IsDepiction == 0]
    c = c[((c.XMax - c.XMin) >= min_w) & ((c.YMax - c.YMin) >= min_h)].sample(frac=1, random_state=SEED)
    c = c.groupby("ImageID").head(per_image)
    return c.groupby("LabelName").head(n) if len(mids) > 1 else c.head(n)

oi_csv = f"{DATA}/oi.csv"
if os.path.exists(oi_csv):
    oi_rows = pd.read_csv(oi_csv).to_dict("records"); print("Open Images already done")
else:
    tr, va = read_boxes(TRAIN_CSV), read_boxes(VAL_CSV)
    # Person boxes only from images with no Man/Woman/Boy/Girl box, so they are not the same people again.
    tr_gendered_imgs = set(tr.ImageID[tr.LabelName.isin(GENDERED)])
    jobs = []   # (box row, split, source, y, g, face, folder)
    def add(df, split_fn, source, y_of, g_of, face, folder):
        for i, r in enumerate(df.itertuples(index=False)):
            jobs.append((r, split_fn(i), source, y_of(r), g_of(r), face, folder))
    ym = {MID["Man"]: 0, MID["Woman"]: 1}
    gm = {MID["Man"]: 0, MID["Woman"]: 1, MID["Boy"]: 0, MID["Girl"]: 1}
    tv = lambda i: "val" if i % 20 == 0 else "train"
    add(pick(tr, {MID["Man"], MID["Woman"]}, OI_GENDER_PER_CLASS), tv, "oi_gender", lambda r: ym[r.LabelName], lambda r: gm[r.LabelName], 0, "train")
    add(pick(tr, {MID["Boy"], MID["Girl"]}, OI_KIDS_PER_CLASS), tv, "oi_kid", lambda r: -1, lambda r: gm[r.LabelName], 0, "train")
    add(pick(tr[~tr.ImageID.isin(tr_gendered_imgs)], {MID["Person"]}, OI_PERSON), tv, "oi_person", lambda r: -1, lambda r: -1, 0, "train")
    add(pick(tr, {MID["Human face"]}, OI_FACE, min_w=0.03, min_h=0.03), tv, "oi_face", lambda r: -1, lambda r: -1, 1, "train")
    add(pick(tr, OTHER_MIDS, OTHER_TRAIN // len(OTHER_MIDS) + 1, 1, True).head(OTHER_TRAIN), tv, "other", lambda r: 4, lambda r: -1, 0, "train")
    add(pick(va, {MID["Man"], MID["Woman"]}, OI_TEST_PER_CLASS), lambda i: "test", "oi_gender", lambda r: ym[r.LabelName], lambda r: gm[r.LabelName], 0, "validation")
    add(pick(va, OTHER_MIDS, OTHER_TEST // len(OTHER_MIDS) + 1, 1, True).head(OTHER_TEST), lambda i: "test", "other", lambda r: 4, lambda r: -1, 0, "validation")
    print(Counter((j[1], j[2]) for j in jobs))

    by_image = {}
    for j in jobs: by_image.setdefault((j[6], j[0].ImageID), []).append(j)

    def fetch(key):
        folder, image_id = key; out = []
        try:
            data = urllib.request.urlopen(f"https://s3.amazonaws.com/open-images-dataset/{folder}/{image_id}.jpg", timeout=30).read()
            im = Image.open(io.BytesIO(data)).convert("RGB"); W, H = im.size
        except Exception:
            return out
        for r, split, source, y, g, face, _ in by_image[key]:
            x0, x1, y0, y1 = r.XMin * W, r.XMax * W, r.YMin * H, r.YMax * H
            if face:   # as the app crops faces: a square 2.2 × the face, centred on it
                s = max(x1 - x0, y1 - y0) * 2.2 / 2; cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
                x0, x1, y0, y1 = cx - s, cx + s, cy - s, cy + s
            else:      # a little context, like a detector box
                mx, my = (x1 - x0) * 0.08, (y1 - y0) * 0.05; x0, x1, y0, y1 = x0 - mx, x1 + mx, y0 - my, y1 + my
            crop = im.crop((max(0, x0), max(0, y0), min(W, x1), min(H, y1)))
            name = f"oi_{source}_{image_id}_{int(r.XMin*1000)}_{int(r.YMin*1000)}"
            lum = save(crop, name)
            out.append(row(name=name, split=split, source=source, y=y, g=g, face=face,
                           occluded=int(r.IsOccluded == 1), truncated=int(r.IsTruncated == 1),
                           small=int(max(r.XMax - r.XMin, r.YMax - r.YMin) < 0.2), dark=int(lum < 60)))
        return out

    oi_rows, keys = [], list(by_image)
    with cf.ThreadPoolExecutor(96) as ex:
        for n, res in enumerate(ex.map(fetch, keys)):
            oi_rows += res
            if n % 10000 == 0: print(n, "/", len(keys), "images", flush=True)
    print("saved", len(oi_rows), "of", len(jobs), "crops")
    pd.DataFrame(oi_rows).to_csv(oi_csv, index=False)

man = pd.DataFrame(ff_rows + oi_rows)
man["path"] = DATA + "/img/" + man["name"] + ".jpg"
man["hard"] = ((man.occluded + man.truncated + man.small + man.dark) > 0).astype(int)
print(man.groupby(["split", "source"]).size())
""")

md("""
## The teacher labels every crop

SigLIP looks at each crop twice (as is and mirrored, stretched to a square) and gives four
probabilities: man, woman, boy, girl. With `TEACHER_MODE = "blend"` the zero-shot answer (from several prompts per
label, averaged) is averaged with a small linear head trained here on SigLIP's features and the human labels.
""")

code(r"""
#@title 5. Teacher: SigLIP features → soft labels
from transformers import AutoModel, AutoProcessor
from sklearn.linear_model import LogisticRegression
tl_path = f"{OUT}/teacher_labels.npz"
PROMPTS = {
 "man": ["a photo of a man", "a photo of an adult man", "a photo of a male person", "a close-up photo of a man",
         "a blurry photo of a man", "a dark photo of a man", "a photo of a man seen from the side",
         "a photo of a man seen from behind", "a photo of a man wearing a face mask", "a photo of a man wearing a cap",
         "a low-resolution photo of a man", "a photo of a man in a tv show"],
 "woman": ["a photo of a woman", "a photo of an adult woman", "a photo of a female person", "a close-up photo of a woman",
           "a blurry photo of a woman", "a dark photo of a woman", "a photo of a woman seen from the side",
           "a photo of a woman seen from behind", "a photo of a woman wearing a face mask", "a photo of a woman wearing a cap",
           "a low-resolution photo of a woman", "a photo of a woman in a tv show"],
 "boy": ["a photo of a boy", "a photo of a little boy", "a photo of a male child", "a close-up photo of a boy",
         "a blurry photo of a boy", "a photo of a young boy seen from the side"],
 "girl": ["a photo of a girl", "a photo of a little girl", "a photo of a female child", "a close-up photo of a girl",
          "a blurry photo of a girl", "a photo of a young girl seen from the side"]}

if os.path.exists(tl_path):
    z = np.load(tl_path, allow_pickle=True); tl = dict(zip(z["names"], z["probs"])); print("teacher labels already done")
else:
    proc = AutoProcessor.from_pretrained(TEACHER)
    teacher = AutoModel.from_pretrained(TEACHER, torch_dtype=torch.float16).cuda().eval()
    v2 = "siglip2" in TEACHER
    with torch.no_grad():
        txt = []
        for lab in LABELS[:4]:
            t = proc.tokenizer([p.lower() if v2 else p for p in PROMPTS[lab]], padding="max_length", max_length=64,
                               truncation=True, return_tensors="pt").to("cuda")
            e = torch.nn.functional.normalize(teacher.get_text_features(input_ids=t["input_ids"]).float(), dim=-1)
            txt.append(torch.nn.functional.normalize(e.mean(0), dim=-1))
        txt = torch.stack(txt); scale = teacher.logit_scale.exp().float()
    vision = torch.nn.DataParallel(teacher.vision_model) if torch.cuda.device_count() > 1 else teacher.vision_model
    head_proj = getattr(teacher, "visual_projection", None)

    class TDS(torch.utils.data.Dataset):
        def __init__(s, paths): s.p = paths
        def __len__(s): return len(s.p)
        def __getitem__(s, i):
            im = Image.open(s.p[i]).convert("RGB")      # the processor stretches it to a square
            x = proc.image_processor(images=[im, ImageOps.mirror(im)], return_tensors="pt")["pixel_values"]
            return x
    people = man[man.y != 4].reset_index(drop=True)
    dl = torch.utils.data.DataLoader(TDS(people.path.tolist()), batch_size=TEACHER_BATCH, num_workers=os.cpu_count(),
                                     pin_memory=True)
    feats = []; t0 = time.time()
    with torch.no_grad():
        for n, x in enumerate(dl):
            b = x.shape[0]; x = x.flatten(0, 1).cuda(non_blocking=True).half()
            f = vision(pixel_values=x).pooler_output
            if head_proj is not None: f = head_proj(f)
            f = torch.nn.functional.normalize(f.float(), dim=-1).view(b, 2, -1).mean(1)
            feats.append(torch.nn.functional.normalize(f, dim=-1).cpu())
            if n % 200 == 0: print(f"teacher {n * TEACHER_BATCH}/{len(people)}  {time.time()-t0:.0f}s", flush=True)
    F = torch.cat(feats)
    zs = torch.softmax(scale.cpu() * F @ txt.cpu().T, 1).numpy()
    probs = zs
    if TEACHER_MODE in ("head", "blend"):
        # Linear head on the human labels with a known age: FairFace (all) and Open Images Man/Woman (adults).
        lab = people[(people.split == "train") & (people.y >= 0)].index.values
        rs = np.random.RandomState(SEED); lab = rs.choice(lab, min(len(lab), 120000), replace=False)
        lr = LogisticRegression(C=1.0, max_iter=2000).fit(F[lab].numpy(), people.y.values[lab])
        hp = lr.predict_proba(F.numpy())[:, np.argsort(lr.classes_)]
        probs = hp if TEACHER_MODE == "head" else (zs + hp) / 2
    tl = dict(zip(people["name"].values, probs.astype(np.float32)))
    np.savez(tl_path, names=people["name"].values, probs=probs.astype(np.float32), zs=zs.astype(np.float16))
    del teacher, vision, F; torch.cuda.empty_cache()

man["t"] = [tl.get(n) for n in man["name"]]
# How often the teacher disagrees with the human gender label (a check on both)
hm = man[(man.g >= 0) & man["t"].notna()]
tf = np.array([t[1] + t[3] for t in hm["t"]])
print("teacher agrees with human gender:", {s: round(float(((tf[hm.source.values == s] > .5) == (hm.g.values[hm.source.values == s] == 1)).mean()), 3)
                                           for s in hm.source.unique()})
""")

md("## Training the students")

code(r"""
#@title 6. Data loaders (with low / coloured light, masks and caps)
import torchvision, timm
from torchvision import transforms as T
from torch.utils.data import DataLoader, WeightedRandomSampler
MEAN, STD = [0.485, 0.456, 0.406], [0.229, 0.224, 0.225]

class AppLikeQuality:   # a person cut out of a picture shrunk to 320 px is small and soft; web pictures are JPEGs
    def __call__(self, im):
        if random.random() < 0.6:
            s = random.randint(24, 112)
            im = im.resize((s, s), random.choice([Image.BILINEAR, Image.BICUBIC, Image.BOX])).resize((IMG, IMG), Image.BILINEAR)
        if random.random() < 0.35:
            buf = io.BytesIO(); im.save(buf, "JPEG", quality=random.randint(25, 75)); buf.seek(0); im = Image.open(buf).convert("RGB")
        if random.random() < 0.15:
            im = im.filter(ImageFilter.GaussianBlur(random.uniform(0.5, 1.6)))
        return im

TINTS = [(1.0, .45, .45), (1.0, .6, .3), (.5, .6, 1.0), (.4, .9, .6), (1.0, .85, .55), (.8, .5, 1.0)]
class Light:            # dim scenes, red / blue / warm stage and street light, sensor noise
    def __call__(self, im):
        a = None
        if random.random() < 0.25:
            a = np.asarray(im, np.float32) / 255
            a = a ** random.uniform(1.4, 3.0) * random.uniform(0.35, 0.9)
        if random.random() < 0.2:
            a = (np.asarray(im, np.float32) / 255) if a is None else a
            t = np.array(random.choice(TINTS), np.float32); k = random.uniform(0.4, 1.0)
            a = a * (1 - k + k * t)
        if a is None: return im
        if random.random() < 0.5: a = a + np.random.normal(0, random.uniform(0.01, 0.05), a.shape)
        return Image.fromarray((np.clip(a, 0, 1) * 255).astype(np.uint8))

MASK_COLOURS = [(170, 205, 230), (235, 235, 235), (30, 30, 35), (120, 170, 150), (90, 130, 200)]
CAP_COLOURS = [(90, 150, 140), (100, 140, 200), (230, 230, 230), (25, 25, 30), (170, 40, 40), (60, 70, 120)]
class MaskCap:          # face crops only: the face sits in the middle (FairFace, and our 2.2× face crops)
    def __call__(self, im, face):
        if not face: return im
        w, h = im.size; d = ImageDraw.Draw(im); j = lambda v: v * random.uniform(0.92, 1.08)
        if random.random() < 0.12:   # surgical / cloth mask over nose and mouth
            c = random.choice(MASK_COLOURS)
            d.polygon([(j(.31) * w, j(.56) * h), (j(.69) * w, j(.56) * h), (j(.66) * w, j(.76) * h),
                       (.5 * w, j(.82) * h), (j(.34) * w, j(.76) * h)], fill=c)
        if random.random() < 0.10:   # surgical cap or cap over the hair
            c = random.choice(CAP_COLOURS)
            d.ellipse([j(.27) * w, j(.12) * h, j(.73) * w, j(.42) * h], fill=c)
            if random.random() < 0.4: d.rectangle([j(.30) * w, j(.33) * h, j(.75) * w, j(.37) * h], fill=c)   # brim
        return im

train_tf = T.Compose([
    T.RandomResizedCrop(IMG, scale=(0.55, 1.0), ratio=(0.8, 1.25)),
    AppLikeQuality(), Light(),
    T.RandomHorizontalFlip(), T.ColorJitter(0.3, 0.3, 0.25, 0.03), T.RandomGrayscale(0.05),
    T.ToTensor(), T.Normalize(MEAN, STD), T.RandomErasing(p=0.2, scale=(0.02, 0.15)),
])
eval_tf = T.Compose([T.Resize((IMG, IMG)), T.ToTensor(), T.Normalize(MEAN, STD)])
eval_small_tf = T.Compose([T.Resize((64, 64)), T.Resize((IMG, IMG)), T.ToTensor(), T.Normalize(MEAN, STD)])
mask_cap = MaskCap()

def teacher_target(t, y):
    # The teacher's four probabilities, softened by KD_T. Where no human gave an age, part of its "child" share
    # goes back to the adult of the same gender (CHILD_KD_SHRINK).
    if t is None: return np.full(5, -1, np.float32)
    t = np.asarray(t, np.float64).copy()
    if y < 0:
        for c, a in ((2, 0), (3, 1)): moved = t[c] * (1 - CHILD_KD_SHRINK); t[c] -= moved; t[a] += moved
    t = np.exp(np.log(np.clip(t, 1e-6, 1)) / KD_T); t /= t.sum()
    return np.append(t, 0.0).astype(np.float32)

class DS(torch.utils.data.Dataset):
    def __init__(s, df, tf, train=False):
        s.df, s.tf, s.train = df.reset_index(drop=True), tf, train
        s.tt = np.stack([teacher_target(t, y) for t, y in zip(s.df["t"], s.df["y"])])
    def __len__(s): return len(s.df)
    def __getitem__(s, i):
        r = s.df.iloc[i]; im = pad_square(Image.open(r.path).convert("RGB"))   # as the app pads crops
        if s.train: im = mask_cap(im, r.face)
        return s.tf(im), int(r.y), int(r.g), torch.from_numpy(s.tt[i])

splits = {k: man[man.split == k] for k in ("train", "val", "test")}
ds_train = DS(splits["train"], train_tf, True)
# Balance sources and labels (unlabelled crops by the teacher's guess) so none dominates.
d = ds_train.df
key = d.source + "_" + np.where(d.y >= 0, d.y, np.where(d.g >= 0, d.g + 10, [int(np.argmax(t)) + 20 if t is not None else -1 for t in d["t"]])).astype(str)
src_w = {"ff": 1.0, "oi_gender": 1.0, "oi_kid": 0.3, "oi_person": 1.0, "oi_face": 0.6, "other": 0.5}
cnt = Counter(key)
weights = np.array([src_w[s] / cnt[k] for s, k in zip(d.source, key)])
workers = os.cpu_count() or 2
def loader(dset, **kw): return DataLoader(dset, num_workers=workers, pin_memory=True, **kw)
dl_train = loader(ds_train, batch_size=BATCH, sampler=WeightedRandomSampler(weights, SAMPLES_PER_EPOCH, replacement=True),
                  persistent_workers=True, drop_last=True)
val_df = splits["val"][splits["val"].y >= 0]
dl_val = loader(DS(val_df, eval_tf), batch_size=256)
dl_test = loader(DS(splits["test"], eval_tf), batch_size=256)
dl_test_small = loader(DS(splits["test"], eval_small_tf), batch_size=256)
print({k: len(v) for k, v in splits.items()}, "train samples per epoch:", SAMPLES_PER_EPOCH)
""")

code(r"""
#@title 7. Students
class LiteNorm(torch.nn.Module):
    # The app feeds ImageNet mean/std; tf_efficientnet_lite0 was trained on (x - 0.5) / 0.5. Convert inside the model.
    def __init__(s, m):
        super().__init__(); s.m = m
        mean, std = torch.tensor(MEAN).view(1, 3, 1, 1), torch.tensor(STD).view(1, 3, 1, 1)
        s.register_buffer("a", std / 0.5); s.register_buffer("b", (mean - 0.5) / 0.5)
    def forward(s, x): return s.m(x * s.a + s.b)
    def features(s, x): return s.m.forward_head(s.m.forward_features(x * s.a + s.b), pre_logits=True)

def build(name):
    if name == "mnv3_small":
        m = torchvision.models.mobilenet_v3_small(weights="IMAGENET1K_V1"); m.classifier[3] = torch.nn.Linear(1024, 5)
    elif name == "mnv3_large":
        m = torchvision.models.mobilenet_v3_large(weights="IMAGENET1K_V2"); m.classifier[3] = torch.nn.Linear(1280, 5)
    elif name == "effnet_lite0":
        m = LiteNorm(timm.create_model("tf_efficientnet_lite0.in1k", pretrained=True, num_classes=5))
    return m

def static_same_pad(model, size=224):
    # timm's TF-style "same" padding is worked out at run time (shape ops that break fp16 conversion and add
    # work on the phone). For a fixed 224×224 input it is a fixed zero pad: swap each such conv for pad + conv.
    sizes, hooks = {}, []
    for name, mod in model.named_modules():
        if type(mod).__name__.startswith("Conv2dSame"):
            hooks.append(mod.register_forward_pre_hook(lambda m, i, n=name: sizes.__setitem__(n, i[0].shape[-2:])))
    with torch.no_grad(): model(torch.zeros(1, 3, size, size))
    for h in hooks: h.remove()
    for name, (ih, iw) in sizes.items():
        parent, attr = model, name
        if "." in name:
            pname, attr = name.rsplit(".", 1); parent = model.get_submodule(pname)
        c = getattr(parent, attr)
        def pad(i, k, s, d): return max((math.ceil(i / s) - 1) * s + (k - 1) * d + 1 - i, 0)
        ph, pw = pad(ih, c.kernel_size[0], c.stride[0], c.dilation[0]), pad(iw, c.kernel_size[1], c.stride[1], c.dilation[1])
        conv = torch.nn.Conv2d(c.in_channels, c.out_channels, c.kernel_size, c.stride, 0, c.dilation, c.groups, c.bias is not None)
        conv.load_state_dict(c.state_dict())
        setattr(parent, attr, torch.nn.Sequential(torch.nn.ZeroPad2d((pw // 2, pw - pw // 2, ph // 2, ph - ph // 2)), conv))
    return model

def embed_fn(name, m):   # backbone embedding for re-identification (before the last layer)
    if name == "effnet_lite0": return m.features
    return lambda x: m.classifier[:3](torch.flatten(m.avgpool(m.features(x)), 1))

def loss_fn(z, y, g, tt):
    ls = torch.log_softmax(z, 1)
    has_y, has_g, has_t = y >= 0, (y < 0) & (g >= 0), tt[:, 0] >= 0
    ce = torch.nn.functional.cross_entropy(z, y.clamp(min=0), label_smoothing=0.1, reduction="none")
    male = torch.logsumexp(ls[:, [0, 2]], 1); female = torch.logsumexp(ls[:, [1, 3]], 1)
    gl = -torch.where(g == 1, female, male)                         # gender known, age not (Open Images Boy/Girl)
    human = torch.where(has_y, ce, torch.where(has_g, gl, torch.zeros_like(ce)))
    kd = -(tt.clamp(min=0) * torch.log_softmax(z / KD_T, 1)).sum(1) * KD_T ** 2
    w_h = torch.where(has_y | has_g, torch.full_like(ce, ALPHA_HUMAN), torch.zeros_like(ce))
    w_h = torch.where(~has_t & (has_y | has_g), torch.ones_like(ce), w_h)   # "other" and anything without a teacher label
    w_t = torch.where(has_t, 1 - w_h, torch.zeros_like(ce))
    return (w_h * human + w_t * kd).mean()

@torch.no_grad()
def predict(model, dl):
    model.eval(); P = []
    for x, *_ in dl:
        with torch.autocast("cuda", dtype=torch.float16):
            P.append(torch.softmax(model(x.cuda(non_blocking=True).to(memory_format=torch.channels_last)).float(), 1).cpu())
    return torch.cat(P).numpy()

def men_covered(fem, y, safe):
    # Share of men covered when the threshold is set so at most `safe` of women would be shown (lower is better).
    w = np.sort(fem[y == 1]); m = fem[y == 0]
    if len(w) == 0 or len(m) == 0: return None
    k = int(np.floor(safe * len(w))); t = w[k] if k < len(w) else 1.0
    return round(float((m >= t).mean()), 4)

def val_score(P, y):
    fem = (P[:, 1] + P[:, 3]) / P[:, :4].sum(1)
    adult = np.isin(y, [0, 1]); yy = np.where(y == 1, 1, 0)
    return -men_covered(fem[adult], yy[adult], 0.02)   # choose the epoch that covers fewest men at ≤2% women shown

def train_student(name):
    model = build(name).cuda().to(memory_format=torch.channels_last)
    opt = torch.optim.AdamW(model.parameters(), lr=1.5e-3 if name == "mnv3_small" else 1e-3, weight_decay=0.05)
    steps = EPOCHS * len(dl_train)
    sched = torch.optim.lr_scheduler.OneCycleLR(opt, max_lr=opt.param_groups[0]["lr"], total_steps=steps, pct_start=0.1)
    scaler = torch.amp.GradScaler()
    best, best_state, start, ckpt = -9, None, 0, f"{OUT}/checkpoint_{name}.pt"
    if os.path.exists(ckpt):
        c = torch.load(ckpt, map_location="cuda", weights_only=False)
        model.load_state_dict(c["model"]); opt.load_state_dict(c["opt"]); sched.load_state_dict(c["sched"])
        best, best_state, start = c["best"], c["best_state"], c["epoch"] + 1
        print(name, "resuming at epoch", start + 1)
    yv = val_df.y.values
    for ep in range(start, EPOCHS):
        model.train(); t0 = time.time(); total = 0
        for x, y, g, tt in dl_train:
            x = x.cuda(non_blocking=True).to(memory_format=torch.channels_last)
            y, g, tt = y.cuda(non_blocking=True), g.cuda(non_blocking=True), tt.cuda(non_blocking=True)
            with torch.autocast("cuda", dtype=torch.float16):
                z = model(x)
            loss = loss_fn(z.float(), y, g, tt)
            opt.zero_grad(set_to_none=True); scaler.scale(loss).backward(); scaler.step(opt); scaler.update(); sched.step()
            total += loss.item()
        P = predict(model, dl_val); s = val_score(P, yv); acc = (P.argmax(1) == yv).mean()
        print(f"{name} epoch {ep+1}/{EPOCHS} loss {total/len(dl_train):.3f} val acc {acc:.4f} "
              f"men covered at ≤2% women shown {-s:.3f} ({time.time()-t0:.0f}s)", flush=True)
        if s > best: best, best_state = s, {k: v.detach().clone() for k, v in model.state_dict().items()}
        torch.save({"model": model.state_dict(), "opt": opt.state_dict(), "sched": sched.state_dict(),
                    "best": best, "best_state": best_state, "epoch": ep}, ckpt)
    model.load_state_dict(best_state); torch.save(best_state, f"{OUT}/gender_age_{name}.pt")
    return model

models = {}
for name in STUDENTS:
    models[name] = train_student(name)
""")

md("## Test report (held-out images no model saw)")

code(r"""
#@title 8. Accuracy and safety numbers (same table as version 2, plus "men covered")
test = splits["test"].reset_index(drop=True)
Y = test.y.values; is_face_all = test.face.values == 1
race_names = ['East Asian', 'Indian', 'Black', 'White', 'Middle Eastern', 'Latino_Hispanic', 'Southeast Asian']

def evaluate(P, Ps=None):
    rep = {"n_test": int(len(Y))}
    def conf(mask):
        m = np.zeros((5, 5), int)
        for t, p in zip(Y[mask], P[mask].argmax(1)): m[t, p] += 1
        return m.tolist()
    for label, mask in (("faces", is_face_all), ("bodies", ~is_face_all), ("all", np.ones_like(is_face_all))):
        rep[f"accuracy_{label}"] = float((P[mask].argmax(1) == Y[mask]).mean())
        rep[f"confusion_{label}"] = conf(mask)
    is_other = Y == 4; person = ~is_other
    P4 = P[:, :4] / P[:, :4].sum(1, keepdims=True)
    fem_true = np.isin(Y, [1, 3]); fem_p = P4[:, 1] + P4[:, 3]
    is_face = is_face_all & person
    rep["gender_accuracy_faces"] = float(((fem_p > 0.5) == fem_true)[is_face].mean())
    rep["gender_accuracy_bodies"] = float(((fem_p > 0.5) == fem_true)[~is_face & person].mean())
    for OTHER_T in (0.5, 0.6, 0.7, 0.8):
        rep[f"other_at_{OTHER_T}"] = dict(
            non_people_recognised=round(float((P[is_other, 4] >= OTHER_T).mean()), 4) if is_other.any() else None,
            people_called_other=round(float((P[person, 4] >= OTHER_T).mean()), 4),
            women_called_other=round(float((P[Y == 1, 4] >= OTHER_T).mean()), 4))
    if Ps is not None:
        Ps4 = Ps[:, :4] / Ps[:, :4].sum(1, keepdims=True); fem_ps = Ps4[:, 1] + Ps4[:, 3]
        rep["gender_accuracy_small_faces"] = float(((fem_ps > 0.5) == fem_true)[is_face].mean())
        rep["gender_accuracy_small_bodies"] = float(((fem_ps > 0.5) == fem_true)[~is_face & person].mean())
        men_body = (Y == 0) & ~is_face; women_body = (Y == 1) & ~is_face
        rep["small_bodies_men_blurred_at_0.85"] = round(float((fem_ps[men_body] > 0.15).mean()), 4)
        rep["small_bodies_women_passing_at_0.85"] = round(float((fem_ps[women_body] <= 0.15).mean()), 4)
    child_p = P4[:, 2] + P4[:, 3]; adult = np.isin(Y, [0, 1]); child = np.isin(Y, [2, 3])
    rows = []
    for CHILD_T in (0.8, 0.9, 0.95):
        for GENDER_T in (0.7, 0.8, 0.85, 0.9):
            women = fem_true & adult; men = ~fem_true & adult
            rows.append(dict(child_t=CHILD_T, gender_t=GENDER_T,
                adults_wrongly_shown_as_children=round(float(((child_p >= CHILD_T) & adult).sum() / max(1, adult.sum())), 4),
                children_recognised=round(float(((child_p >= CHILD_T) & child).sum() / max(1, child.sum())), 4),
                women_wrongly_shown_to_men=round(float((((1 - fem_p) >= GENDER_T) & women & (child_p < CHILD_T)).sum() / max(1, women.sum())), 4),
                men_wrongly_shown_to_women=round(float(((fem_p >= GENDER_T) & men & (child_p < CHILD_T)).sum() / max(1, men.sum())), 4),
                unsure_share=round(float(((np.maximum(fem_p, 1 - fem_p) < GENDER_T) & (child_p < CHILD_T) & person).sum() / max(1, person.sum())), 4)))
    rep["safety"] = rows
    # The headline: men covered when at most 2% / 5% of women would be shown (adults; lower is better)
    sets = {"faces": is_face & adult, "bodies": ~is_face & adult, "all": adult,
            "hard": adult & (test.hard.values == 1), "hard_dark": adult & (test.dark.values == 1),
            "hard_occluded_or_cut": adult & ((test.occluded.values + test.truncated.values) > 0),
            "hard_small": adult & (test.small.values == 1)}
    rep["men_covered"] = {k: {"n_men": int((m & (Y == 0)).sum()), "n_women": int((m & (Y == 1)).sum()),
                              "at_2pct_women_shown": men_covered(fem_p[m], Y[m], 0.02),
                              "at_5pct_women_shown": men_covered(fem_p[m], Y[m], 0.05)} for k, m in sets.items()}
    per_race = {}
    for i, rc in enumerate(test.race.values):
        if rc >= 0 and person[i]: per_race.setdefault(race_names[int(rc)], []).append((fem_p[i] > 0.5) == fem_true[i])
    rep["gender_accuracy_by_race"] = {k: round(float(np.mean(v)), 4) for k, v in per_race.items()}
    return rep

report = {"version": 3, "teacher": {"model": TEACHER, "mode": TEACHER_MODE}, "students": {}}
# The teacher on the same test images (people only; "other" rows get the teacher's view as a person)
Pt = np.stack([np.append(t, 0.0) if t is not None else np.array([.25, .25, .25, .25, 0.]) for t in test["t"]])
report["teacher"]["test"] = {k: v for k, v in evaluate(Pt).items() if k in ("men_covered", "gender_accuracy_faces", "gender_accuracy_bodies", "safety")}
for name, model in models.items():
    report["students"][name] = evaluate(predict(model, dl_test), predict(model, dl_test_small))
    mc = report["students"][name]["men_covered"]
    print(f"{name:13s} men covered at ≤2% / ≤5% women shown — faces {mc['faces']['at_2pct_women_shown']} / {mc['faces']['at_5pct_women_shown']}"
          f", bodies {mc['bodies']['at_2pct_women_shown']} / {mc['bodies']['at_5pct_women_shown']}"
          f", hard {mc['hard']['at_2pct_women_shown']} / {mc['hard']['at_5pct_women_shown']}")
mc = report["teacher"]["test"]["men_covered"]
print(f"{'teacher':13s} men covered at ≤2% / ≤5% women shown — faces {mc['faces']['at_2pct_women_shown']} / {mc['faces']['at_5pct_women_shown']}"
      f", bodies {mc['bodies']['at_2pct_women_shown']} / {mc['bodies']['at_5pct_women_shown']}, hard {mc['hard']['at_2pct_women_shown']} / {mc['hard']['at_5pct_women_shown']}")
""")

md("## Export for the app")

code(r"""
#@title 9. Export: ONNX fp32 / fp16 / int8 per student, plus a re-identification variant; zip
import onnx, onnxruntime as ort
from onnxconverter_common import float16
from onnxruntime.quantization import quantize_static, CalibrationDataReader, QuantFormat, QuantType

class WithSoftmax(torch.nn.Module):
    def __init__(s, m): super().__init__(); s.m = m
    def forward(s, x): return torch.softmax(s.m(x), 1)

class WithEmbedding(torch.nn.Module):    # outputs probs and a unit-length backbone embedding (to spot a track switching person)
    def __init__(s, m, f): super().__init__(); s.m, s.f = m, f
    def forward(s, x): return torch.softmax(s.m(x), 1), torch.nn.functional.normalize(s.f(x), dim=1)

def onnx_export(module, path, outputs):
    # torch.onnx.export puts the module back into its earlier train/eval mode afterwards; a fresh wrapper is in
    # train mode, which would switch the student's BatchNorm to training too. So keep everything in eval.
    module.eval()
    kw = dict(input_names=["image"], output_names=outputs, dynamic_axes={"image": {0: "n"}, **{o: {0: "n"} for o in outputs}}, opset_version=17)
    try: torch.onnx.export(module, torch.randn(1, 3, IMG, IMG), path, dynamo=False, **kw)
    except TypeError: torch.onnx.export(module, torch.randn(1, 3, IMG, IMG), path, **kw)
    onnx.checker.check_model(onnx.load(path))

calib_idx = np.random.RandomState(1).choice(len(val_df), min(256, len(val_df)), replace=False)
calib_ds = DS(val_df, eval_tf)
class Calib(CalibrationDataReader):
    def __init__(s): s.i = 0
    def get_next(s):
        if s.i >= len(calib_idx): return None
        x = calib_ds[int(calib_idx[s.i])][0][None].numpy(); s.i += 1; return {"image": x}

def run_onnx(path):
    sess = ort.InferenceSession(path, providers=["CPUExecutionProvider"]); P = []
    for x, *_ in dl_test: P.append(sess.run(["probs"], {"image": x.numpy()})[0])
    return np.concatenate(P)

files = ["report.json", "teacher_labels.npz"]
for name, model in models.items():
    cpu = model.float().cpu().eval().to(memory_format=torch.contiguous_format)
    if name == "effnet_lite0": static_same_pad(cpu.m)    # fixed padding for 224×224: same maths, exports cleanly
    base = f"gender_age_{name}"
    onnx_export(WithSoftmax(cpu), f"{OUT}/{base}.onnx", ["probs"])
    onnx.save(float16.convert_float_to_float16(onnx.load(f"{OUT}/{base}.onnx"), keep_io_types=True), f"{OUT}/{base}.fp16.onnx")
    quantize_static(f"{OUT}/{base}.onnx", f"{OUT}/{base}.int8.onnx", Calib(), quant_format=QuantFormat.QDQ,
                    per_channel=True, activation_type=QuantType.QUInt8, weight_type=QuantType.QInt8)
    onnx_export(WithEmbedding(cpu, embed_fn(name, cpu)), f"{OUT}/{base}_reid.onnx", ["probs", "embedding"])
    cpu.eval()
    r = report["students"][name]
    r["params"] = int(sum(p.numel() for p in cpu.parameters()))
    with torch.no_grad(): ref = WithSoftmax(cpu)(next(iter(dl_test))[0]).numpy()
    for kind in ("", ".fp16", ".int8"):
        f = f"{base}{kind}.onnx"; P = run_onnx(f"{OUT}/{f}")
        r[f"size_bytes{kind or '.fp32'}"] = os.path.getsize(f"{OUT}/{f}")
        if kind:   # quality after shrinking: the headline numbers again
            ev = evaluate(P); r[f"men_covered{kind}"] = ev["men_covered"]
        r[f"max_diff{kind or '.fp32'}"] = float(np.abs(P[:len(ref)] - ref).max())
    files += [f"{base}.onnx", f"{base}.fp16.onnx", f"{base}.int8.onnx", f"{base}_reid.onnx", f"{base}.pt"]
    print(name, {k: v for k, v in r.items() if k.startswith(("size", "max_diff", "params"))})

report["labels"] = LABELS
report["input"] = "1x3x224x224, RGB, padded to square, resized, ImageNet mean/std; outputs man, woman, boy, girl, other"
report["reid"] = "gender_age_<student>_reid.onnx: same input; outputs probs and 'embedding' (L2-normalised backbone features)"
json.dump(report, open(f"{OUT}/report.json", "w"), indent=1)
with zipfile.ZipFile(f"{OUT}/awwab_gender_age.zip", "w") as z:
    for f in files: z.write(f"{OUT}/{f}", f)
# The crops (~8 GB) would otherwise be saved with the notebook's output; the zip has all that's needed.
import shutil; shutil.rmtree(DATA, ignore_errors=True)
print("DONE: download awwab_gender_age.zip from", OUT)
if not KAGGLE:
    try:
        from google.colab import files as colab_files
        colab_files.download(f"{OUT}/awwab_gender_age.zip")
    except ImportError:
        pass
""")

nb = {
    "cells": CELLS,
    "metadata": {
        "accelerator": "GPU",
        "colab": {"provenance": [], "gpuType": "T4"},
        "kernelspec": {"display_name": "Python 3", "name": "python3"},
        "language_info": {"name": "python"},
    },
    "nbformat": 4,
    "nbformat_minor": 0,
}
out = Path(__file__).with_name("train_gender_age.ipynb")
out.write_text(json.dumps(nb, indent=1, ensure_ascii=False))
print("wrote", out)
