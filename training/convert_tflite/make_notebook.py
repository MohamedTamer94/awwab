"""Builds convert_tflite.ipynb: converts the explicit-image model (GantMan, MIT) and Awwab's
gender/age model to TFLite for LiteRT, and checks each conversion against the original.

Run: python make_notebook.py
"""
import json
from pathlib import Path

CELLS = []
md = lambda t: CELLS.append({"cell_type": "markdown", "metadata": {}, "source": t.strip("\n")})
code = lambda t: CELLS.append({"cell_type": "code", "metadata": {}, "execution_count": None, "outputs": [], "source": t.strip("\n")})

md(r"""
# Awwab — convert models to TFLite (LiteRT)

Converts two models for Awwab's on-device filter and checks that the converted models give the same answers:

1. **Explicit-image model** — GantMan `nsfw_model` MobileNetV2 (MIT), from the nsfwjs repository.
2. **Gender/age model** — the `gender_age.onnx` from the training notebook (you'll be asked to upload it,
   or the whole `awwab_gender_age.zip`).

**How to run:** a CPU runtime is enough. Set `CONVERT_GENDER` in step 1 (False = explicit-image model only,
no upload needed), then Runtime → **Run all**. With `CONVERT_GENDER = True`, an upload button appears: choose the
training zip (or `gender_age.onnx`). At the end `awwab_tflite.zip` downloads — send it back to Claude.
""")

code(r"""
#@title 1. Setup (TensorFlow is already in Colab)
CONVERT_GENDER = False  #@param {type:"boolean"}
import subprocess, sys, os, json, zipfile, io, urllib.request
subprocess.run([sys.executable, "-m", "pip", "install", "-q", "onnx", "onnxruntime",
                "onnx2tf", "onnx_graphsurgeon", "sng4onnx", "psutil", "ai_edge_litert"], check=True)
import numpy as np, tensorflow as tf
from PIL import Image
print("TensorFlow", tf.__version__)
OUT = "/content/out"; os.makedirs(OUT, exist_ok=True)
KERAS_FROM_TFJS = r'''__KERAS__'''
report = {}
""")

code(r"""
#@title 2. Test images (public sample photos bundled with scikit-image, plus noise)
from skimage import data
samples = [data.astronaut(), data.coffee(), data.chelsea(), data.rocket(), data.immunohistochemistry()]
rng = np.random.default_rng(3)
samples += [(rng.random((300, 260, 3)) * 255).astype(np.uint8) for _ in range(3)]
def to224(a):
    return np.asarray(Image.fromarray(a).convert("RGB").resize((224, 224), Image.BILINEAR), np.float32)
X01 = np.stack([to224(a) / 255.0 for a in samples]).astype(np.float32)       # NHWC [0,1]
MEAN, STD = np.array([0.485, 0.456, 0.406], np.float32), np.array([0.229, 0.224, 0.225], np.float32)
XNORM = ((X01 - MEAN) / STD).astype(np.float32)                              # NHWC ImageNet-normalized
print(X01.shape)

def run_tflite(path, x):
    it = tf.lite.Interpreter(model_path=path); it.allocate_tensors()
    i, o = it.get_input_details()[0], it.get_output_details()[0]
    outs = []
    for k in range(len(x)):
        it.set_tensor(i["index"], x[k:k+1]); it.invoke(); outs.append(it.get_tensor(o["index"])[0])
    return np.array(outs), i["shape"].tolist(), o["shape"].tolist()
""")

code(r"""
#@title 3. Explicit-image model: TF.js files → Keras (rebuilt from its own layer list) → TFLite
base = "https://raw.githubusercontent.com/infinitered/nsfwjs/master/models/mobilenet_v2/"
os.makedirs("/content/gantman", exist_ok=True)
for f in ("model.json", "group1-shard1of1"):
    urllib.request.urlretrieve(base + f, f"/content/gantman/{f}")
open("/content/keras_from_tfjs.py", "w").write(KERAS_FROM_TFJS)
sys.path.insert(0, "/content")
import keras_from_tfjs
keras_model = keras_from_tfjs.build("/content/gantman")   # checked equal to the TF.js model (max diff 2e-6)
ref = np.asarray(keras_model.predict(X01, verbose=0))
keras_model.export("/content/nsfw_saved", format="tf_saved_model")

def convert_saved(path, fp16):
    c = tf.lite.TFLiteConverter.from_saved_model("/content/nsfw_saved")
    if fp16:
        c.optimizations = [tf.lite.Optimize.DEFAULT]; c.target_spec.supported_types = [tf.float16]
    open(path, "wb").write(c.convert())

for name, fp16 in (("nsfw_mnv2_fp32.tflite", False), ("nsfw_mnv2_fp16.tflite", True)):
    p = f"{OUT}/{name}"; convert_saved(p, fp16)
    out, ishape, oshape = run_tflite(p, X01)
    report[name] = dict(size=os.path.getsize(p), input=ishape, output=oshape,
                        max_diff=float(np.abs(out - ref).max()), top_agree=float((out.argmax(1) == ref.argmax(1)).mean()))
print(json.dumps({k: v for k, v in report.items() if k.startswith("nsfw")}, indent=1))
""")

code(r"""
#@title 4. Gender/age model: upload, ONNX → TFLite
from google.colab import files
if not CONVERT_GENDER:
    print("Skipped: CONVERT_GENDER is False")
else:
    up = files.upload()
    name = next(iter(up))
    if name.endswith(".zip"):
        zipfile.ZipFile(io.BytesIO(up[name])).extract("gender_age.onnx", "/content")
    else:
        open("/content/gender_age.onnx", "wb").write(up[name])

    import onnxruntime as ort
    sess = ort.InferenceSession("/content/gender_age.onnx")
    ref_g = np.concatenate([sess.run(None, {"image": XNORM[k:k+1].transpose(0, 3, 1, 2)})[0] for k in range(len(XNORM))])

    # onnx2tf turns the model into TensorFlow with NHWC input (1x224x224x3), the layout LiteRT prefers.
    subprocess.run(["onnx2tf", "-i", "/content/gender_age.onnx", "-o", "/content/gender_tf", "-ois", "image:1,3,224,224", "-n"], check=True)
    for src, dst in (("gender_age_float32.tflite", "gender_age_fp32.tflite"), ("gender_age_float16.tflite", "gender_age_fp16.tflite")):
        p = f"{OUT}/{dst}"; os.replace(f"/content/gender_tf/{src}", p)
        out, ishape, oshape = run_tflite(p, XNORM)
        report[dst] = dict(size=os.path.getsize(p), input=ishape, output=oshape,
                           max_diff=float(np.abs(out - ref_g).max()), top_agree=float((out.argmax(1) == ref_g.argmax(1)).mean()))
    print(json.dumps({k: v for k, v in report.items() if k.startswith("gender")}, indent=1))
""")

code(r"""
#@title 5. Download
from google.colab import files
json.dump(report, open(f"{OUT}/convert_report.json", "w"), indent=1)
with zipfile.ZipFile("/content/awwab_tflite.zip", "w") as z:
    for f in os.listdir(OUT):
        z.write(f"{OUT}/{f}", f)
files.download("/content/awwab_tflite.zip")
""")

KERAS_SRC = (Path(__file__).parent / "keras_from_tfjs.py").read_text()
for c in CELLS:
    if c["cell_type"] == "code" and "__KERAS__" in c["source"]:
        c["source"] = c["source"].replace("__KERAS__", KERAS_SRC)
nb = {"cells": CELLS, "metadata": {"colab": {"provenance": []}, "kernelspec": {"display_name": "Python 3", "name": "python3"},
                                   "language_info": {"name": "python"}}, "nbformat": 4, "nbformat_minor": 0}
out = Path(__file__).with_name("convert_tflite.ipynb")
out.write_text(json.dumps(nb, indent=1, ensure_ascii=False))
print("wrote", out)
