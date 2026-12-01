# Gender model v3: a small model taught by SigLIP (plan, 2026-11-18)

v2 covers about half of all men in real TV video at a setting that shows at most 2% of women. Zero-shot SigLIP covers
a fifth (see [gender-model-comparison.md](gender-model-comparison.md)), but it is far too big for a phone. v3 is a
small model that learns SigLIP's judgement (**distillation**). The notebook is ready to run on Kaggle:
`training/gender_age/make_notebook.py` → `train_gender_age.ipynb`.

## 1. The teacher: SigLIP 2 base, blend mode

Measured on this PC with the same two test sets as the comparison: 210 hand-labelled video close-ups (benchmark
only, never for training) and 400 test photos. Third measure: **children recognised when at most 1% of adults would be
taken for a child** (240 FairFace faces). The video column gives a bootstrap 90% interval, because 111 women means
"2% of women" is just 2 people.

| Teacher (all Apache-2.0) | Video: men covered at ≤2% / ≤5% women shown | 90% interval (≤2%) | Photos: same | Children recognised |
|---|---|---|---|---|
| Awwab v2 (body + face, as in the app) | 51% / 42% | | 22% / 11% | 67%¹ |
| SigLIP base, one prompt per label (first comparison) | 20% / 14% | 9–28% | 10% / 5% | 17% |
| SigLIP base, 12 prompts per label, averaged | 20% / 12% | 9–26% | 9% / 5% | 30% |
| **SigLIP 2 base, prompts** | **11% / 11%** | 6–33% | 10% / 6% | 39% |
| **SigLIP 2 base, blend (prompts + linear head)** | **11% / 10%** | 6–30% | 10% / 6% | **44%** |
| SigLIP 2 large (256 px), prompts | 20% / 12% | 9–28% | 10% / 8% | 48% |

¹ v2's number is from its own report, at its own settings, so it can't be compared directly with the other rows.

All teacher rows: crop stretched to a square. Findings:
- **SigLIP 2 beats SigLIP on video** (11% against 20% of men covered) and is as good on photos.
- **Stretching beats padding for the teacher** (base: 20% against 25%; SigLIP 2: 11% against 19%). SigLIP was trained
  on squashed images. So the notebook now stores crops as cut: the teacher sees them stretched, and the students
  pad them to a square as the app does.
- **Averaging several prompts** (blurry, dark, from the side, from behind, with a mask or a cap…) mainly helps with
  children (17% → 30% on base). On gender it changes little.
- **A linear head on SigLIP's features** (trained on Awwab's own human labels; only 1,200 images on this PC) is no
  better on gender, but better on children. **Blending** it with the prompts keeps the best of both. On Kaggle the
  head learns from about 120k labelled crops, so it should do better there.
- **Bigger isn't better here.** SigLIP 2 large covers more men on video (20% against 11%) and slightly more on photos.
  It is somewhat better on children, but costs about 4× more to run. so400m was skipped: about 4 h on this laptop, and
  about 3 h of Kaggle GPU per run to label the training set (base: about 40 min).
- **Caveat:** the intervals overlap. The video set is small and from one show, so "11%" may be anywhere from
  6% to 30%. The teacher was chosen on this set without being fitted to it (only fixed, pre-written settings were
  compared, and nothing was trained on it). A bigger and more varied labelled video set is the most useful next
  measurement.

Scripts (outside the repo, next to the benchmark): `/mnt/data/video-downloads/_output_/awwab-work/cmp/teachers/`
(`embed.py` caches embeddings, `score.py` prints the table, `scores.json`).

## 2. Teacher labels (in the notebook)

The teacher labels every crop (as is and mirrored) with four probabilities: man, woman, boy, girl. All data is
CC BY 4.0 / CC BY 2.0:

| Source | Crops | Human label | Teacher label |
|---|---|---|---|
| FairFace faces | ~97k | gender + age | yes |
| Open Images Man / Woman bodies | 120k | gender, adult | yes |
| Open Images Boy / Girl bodies | 30k | gender only (they include teenagers) | yes: age comes from the teacher |
| **Open Images Person boxes, images with no gendered box** | 120k | none | **only the teacher**: these are the far-away, from-behind, partly hidden people v2 never learnt from |
| Open Images Human face boxes, cut like the app (2.2 × the face) | 60k | none | only the teacher |
| Animals / statues / dolls ("other") | 30k | "other" | no |

The loss is 40% human label (where one exists) plus 60% the teacher's softened probabilities (temperature 2). Where
no human gave an age, half of the teacher's "child" share is moved back to the adult of the same gender, to stay on
the safe side: an adult woman taken for a girl would be shown to users who blur women. The notebook also prints how
often the teacher disagrees with the human gender label per source, as a check on both.

## 3. The students

Same interface as v2: 224×224 ImageNet-normalised input, five softmax outputs, ONNX. New augmentation: dim
light (gamma), coloured stage and street light (red, blue, warm tints) with sensor noise, and drawn masks and caps
on face crops, alongside v2's small and blurry crops and JPEG noise. The epoch kept is the one that covers the fewest
men at ≤2% women shown on validation. Before this, the best epoch was picked by accuracy.

Sizes are from the exported files (smoke-tested on this PC). Phone cost is an estimate from compute (MACs); the
real numbers come from the app's Snapdragon 7 Gen 3 bench once converted:

| Student | Params | fp16 | int8 | Compute | Phone, rough (one crop) |
|---|---|---|---|---|---|
| MobileNetV3-Small (v2's architecture) | 1.5 M | 3.1 MB | 1.9 MB | 0.06 GMAC | ~3 ms (today) |
| MobileNetV3-Large | 4.2 M | 8.4 MB | 4.7 MB | 0.22 GMAC | ~3× Small, ~8–10 ms |
| EfficientNet-Lite0 | 3.4 M | 6.8 MB | 3.9 MB | 0.39 GMAC | ~5× Small fp, closer in int8 (no SE / hard-swish: quantises cleanly) |

The gender model runs per person (and per face) on each sampled frame, so its cost grows with the number of people.
With up to 6 people, Small → Large adds about 30–40 ms to the ~108 ms frame in the worst case. **The size against
accuracy decision is the user's** once the Kaggle report is in. Suggested rule: take Small if it gets within a few
points of the bigger ones on "men covered at ≤2% women shown" (hard subset). Otherwise take the better of Large and
Lite0 in **int8** (4–5 MB, about +3 MB to the APK).

## 4. Re-identification (optional)

Each student is also exported as `gender_age_<student>_reid.onnx`, with a second output `embedding` (L2-normalised
backbone features). The app could compare it between looks of one track to notice when a track switches person.
The main `gender_age_<student>.onnx` keeps the single `probs` output, so `ImageFilter.kt` / `PersonVote.kt` keep
working as they are.

## 5. Report

`report.json` (in the zip) has, per student and for the teacher: v2's full safety table (child × gender thresholds,
now including 0.85), and **men covered at ≤2% / ≤5% women shown** for faces, bodies, all, and a **hard subset**:
Open Images test people who are occluded, cut by the frame, small, or dark, also split by type. The int8 and fp16
files are re-scored, so the loss from shrinking is visible. Fairness per FairFace race group is kept.

## Running it

1. Kaggle: GPU T4 ×2, Internet on, Run All (about 6–8 h with three students; set `STUDENTS` to fewer to save time).
2. Bring back `awwab_gender_age.zip`. On this PC, score the students on the video close-ups, the same way the app
   does (body + face averaged):
   `cmp/venv/bin/python cmp/teachers/eval_v3.py <unzipped folder>`
3. Choose the student (size against accuracy), convert to TFLite as for v2, and set `GENDER_SURE` /
   `GENDER_SURE_FACE` / `CHILD_SURE` again from the new safety table.

## Licences

Code and weights: SigLIP 2 (Apache-2.0, teacher only, never shipped), torchvision (BSD-3-Clause), timm and its
`tf_efficientnet_lite0` weights (Apache-2.0). Data: FairFace (CC BY 4.0), Open Images annotations (CC BY 4.0) and
images (CC BY 2.0). No research-only sets. The video close-ups stay on this PC as a benchmark only.

## Outcome (2026-11-20)

Trained on Kaggle (all three students) and scored on this PC with `eval_v3.py`. Men covered at ≤2% women shown (lower
is better), on the 210 video close-ups (one show, 111 women: wide uncertainty) and the 400 test photos:

| Model | Video | Photos | Size |
|---|---|---|---|
| Awwab v2 (MobileNetV3-Small) | 51% | 21% | about 3 MB |
| v3 MobileNetV3-Small fp16 | 51% | 33% | 3.1 MB |
| v3 **MobileNetV3-Large** fp16 | 47% | 18% | 8.4 MB |
| v3 EfficientNet-Lite0 fp16 | 22% | 22% | 6.8 MB |

- **int8 is unusable for both MobileNetV3 students** (Small falls to chance level, Large gets worse); Lite0 int8 is fine.
- On the 19k-crop test set Large and Lite0 are about equal (all: 19.0% and 19.1%; hard subset: 31% and 33%). Lite0's big
  gap on video comes from the small video set.
- **On the phone (Snapdragon 7 Gen 3, one gender run on a blank crop, 2 threads, median):** v2 34 ms, Large 51 ms,
  Lite0 69 ms. Lite0 felt slower in the browser.
- **Shipped: MobileNetV3-Large fp16.** The gain over v2 on real video is within noise, but it is better on photos and was
  trained on far more varied people; the cost is about 1.5x per gender run. The thresholds were kept from v2.
- **Next:** a bigger, more varied labelled video set (the one measurement that could separate these), and training on
  video-like frames. The converted Lite0 and Large files are kept in `/mnt/data/build-tmp/` (`lite0_tf/`, `large_tf/`).

### Video pipeline changes made alongside (browser)

- A person whose verdict is settled (3+ agreeing, clear looks) is looked at every 10 frames instead of every 3; anyone new
  or borderline keeps the fast rate. A cheap 8×8 thumbnail of the person's box, compared frame to frame, forces a look
  when it jumps (a cut to someone else).
- A face that already says "covered" with at least 97% certainty skips the body run; a face that says "not the target"
  always gets the body as well.
- **Cut-watcher:** a tiny capture every 200 ms (no models) runs the normal frame at once when the whole picture changes,
  instead of waiting out the interval (about 2.5x the models' time, roughly 0.5 s). Measured on the phone: a capture
  costs about 20 ms whatever its size, so at 200 ms the watcher adds about 10% of a thread's time while a video with people plays (150 ms would be 13%).
- **Known limit:** after a cut, a new person can still be visible for a short time (the wait for the watcher plus the
  ~0.2 s the person detector and gender runs take). Covering new people before judging them was tried and dropped: it
  flashed a cover on every man after each cut. Video blurring is marked beta in the settings.
- **Defaults (decided 2026-11-20):** the Recommended and Strict levels turn people-blurring on for images only; videos are
  opt-in in the picker. Reason: a switch-off from "both" to "images" waits 24 hours, which would trap someone in a beta
  feature that costs battery. Someone who already has videos on keeps them, and the level still shows as it was.
