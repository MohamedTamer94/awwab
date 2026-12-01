"""Rebuild a TF.js Keras *layers* model (MobileNetV2-style) as a Keras 3 model, with its weights.

No tensorflowjs package needed. Used by the conversion notebook (then Keras → SavedModel → TFLite).
Usage as a script (for testing): python keras_from_tfjs.py <dir with model.json>
"""
import json
import sys
from pathlib import Path

import numpy as np


def load_weights(src: Path) -> dict:
    d = json.loads((src / "model.json").read_text())
    weights = {}
    for group in d["weightsManifest"]:
        buf = b"".join((src / p).read_bytes() for p in group["paths"])
        off = 0
        for w in group["weights"]:
            shape = w["shape"]
            n = int(np.prod(shape)) if shape else 1
            q = w.get("quantization")
            if q:
                qdt = {"uint8": np.uint8, "uint16": np.uint16}[q["dtype"]]
                raw = np.frombuffer(buf, qdt, n, off)
                off += n * np.dtype(qdt).itemsize
                arr = raw.astype(np.float32) * q["scale"] + q["min"]
            else:
                arr = np.frombuffer(buf, np.float32, n, off).copy()
                off += n * 4
            weights[w["name"]] = arr.reshape(shape).astype(np.float32)
    return weights


def build(src) -> "keras.Model":
    import keras
    from keras import layers

    src = Path(src)
    d = json.loads((src / "model.json").read_text())
    W = load_weights(src)
    cfgs = d["modelTopology"]["model_config"]["config"]["layers"]
    t = {}
    pending = []  # (keras layer, weight list) to set after the model is built
    inp = None
    for L in cfgs:
        cls, c, name = L["class_name"], L["config"], L["name"]
        ins = [t[n[0]] for n in L["inbound_nodes"][0]] if L["inbound_nodes"] else []
        if cls == "InputLayer":
            inp = keras.Input(shape=tuple(c["batch_input_shape"][1:]), name="input")
            t[name] = inp
            continue
        if cls == "Conv2D":
            k = layers.Conv2D(c["filters"], tuple(c["kernel_size"]), strides=tuple(c["strides"]), padding=c["padding"],
                              dilation_rate=tuple(c.get("dilation_rate", [1, 1])), use_bias=c["use_bias"], name=name)
            ws = [W[f"{name}/kernel"]] + ([W[f"{name}/bias"]] if c["use_bias"] else [])
        elif cls == "DepthwiseConv2D":
            k = layers.DepthwiseConv2D(tuple(c["kernel_size"]), strides=tuple(c["strides"]), padding=c["padding"],
                                       depth_multiplier=c.get("depth_multiplier", 1), use_bias=c["use_bias"], name=name)
            ws = [W[f"{name}/depthwise_kernel"]] + ([W[f"{name}/bias"]] if c["use_bias"] else [])
        elif cls == "BatchNormalization":
            scale, center = c.get("scale", True), c.get("center", True)
            k = layers.BatchNormalization(epsilon=c["epsilon"], scale=scale, center=center, name=name)
            ws = ([W[f"{name}/gamma"]] if scale else []) + ([W[f"{name}/beta"]] if center else []) + \
                 [W[f"{name}/moving_mean"], W[f"{name}/moving_variance"]]
        elif cls == "ReLU":
            k = layers.ReLU(max_value=c.get("max_value"), name=name); ws = None
        elif cls == "ZeroPadding2D":
            (pt, pb), (pl, pr) = c["padding"]
            k = layers.ZeroPadding2D(padding=((pt, pb), (pl, pr)), name=name); ws = None
        elif cls == "Add":
            k = layers.Add(name=name); ws = None
        elif cls == "AveragePooling2D":
            k = layers.AveragePooling2D(pool_size=tuple(c["pool_size"]), strides=tuple(c["strides"]), padding=c["padding"], name=name); ws = None
        elif cls == "Flatten":
            k = layers.Flatten(name=name); ws = None
        elif cls == "Dropout":
            t[name] = ins[0]; continue
        elif cls == "Dense":
            k = layers.Dense(c["units"], activation=c["activation"], use_bias=c["use_bias"], name=name)
            ws = [W[f"{name}/kernel"]] + ([W[f"{name}/bias"]] if c["use_bias"] else [])
        else:
            raise SystemExit(f"unsupported layer {cls}")
        t[name] = k(ins if cls == "Add" else ins[0])
        if ws is not None:
            pending.append((k, ws))
    model = keras.Model(inp, t[cfgs[-1]["name"]], name="nsfw_mobilenet_v2")
    for k, ws in pending:
        k.set_weights(ws)
    return model


if __name__ == "__main__":
    m = build(sys.argv[1])
    print(m.count_params(), "parameters")
