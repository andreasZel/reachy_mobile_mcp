import csv
from pathlib import Path

import numpy as np
import timm
import torch
from PIL import Image

ROOT = Path(__file__).resolve().parent
MODELS = ROOT / "models"
DATA = ROOT / "data"
HSEMOTION_ONNX = MODELS / "enet_b0_8_best_afew.onnx"
HSEMOTION_URL = "https://github.com/HSE-asavchenko/face-emotion-recognition/blob/main/models/affectnet_emotions/onnx/enet_b0_8_best_afew.onnx?raw=true"
PRETRAINED = MODELS / "hsemotion_b0_8.pt"
DETECTOR = MODELS / "blaze_face_short_range.tflite"
DETECTOR_URL = "https://storage.googleapis.com/mediapipe-models/face_detector/blaze_face_short_range/float16/latest/blaze_face_short_range.tflite"

MOODS = ["positive", "neutral", "negative"]
AFFECTNET = ["anger", "contempt", "disgust", "fear", "happiness", "neutral", "sadness", "surprise"]
AFFECTNET_TO_MOOD = {"anger": "negative", "contempt": "negative", "disgust": "negative", "fear": "negative", "happiness": "positive", "neutral": "neutral", "sadness": "negative", "surprise": "neutral"}
IMG_SIZE = 224
MEAN = [0.485, 0.456, 0.406]
STD = [0.229, 0.224, 0.225]


def download(url, path):
    import urllib.request
    if path.exists():
        return path
    path.parent.mkdir(parents=True, exist_ok=True)
    print(f"Downloading {path.name}")
    urllib.request.urlretrieve(url, path)
    return path


def convert_hsemotion(onnx_path, out_path):
    import onnx
    from onnx import numpy_helper
    graph = onnx.load(str(onnx_path)).graph
    init = {i.name: torch.from_numpy(numpy_helper.to_array(i).copy()) for i in graph.initializer}
    model = timm.create_model("tf_efficientnet_b0", num_classes=len(AFFECTNET), pretrained=False)
    names = {module: name for name, module in model.named_modules()}
    convs = [m for m in model.modules() if isinstance(m, torch.nn.Conv2d)]
    nodes = [n for n in graph.node if n.op_type == "Conv"]
    if len(convs) != len(nodes):
        raise ValueError(f"{len(nodes)} ONNX convs vs {len(convs)} timm convs")
    modules = dict(model.named_modules())
    state = {}
    for conv, node in zip(convs, nodes):
        name = names[conv]
        weight = init[node.input[1]]
        bias = init[node.input[2]] if len(node.input) > 2 else torch.zeros(weight.shape[0])
        if tuple(weight.shape) != tuple(conv.weight.shape):
            raise ValueError(f"{name}: {tuple(weight.shape)} vs {tuple(conv.weight.shape)}")
        state[f"{name}.weight"] = weight
        if conv.bias is not None:
            state[f"{name}.bias"] = bias
            continue
        bn_name = folded_bn(name)
        bn = modules[bn_name]
        state[f"{bn_name}.weight"] = torch.ones_like(bias)
        state[f"{bn_name}.bias"] = bias
        state[f"{bn_name}.running_mean"] = torch.zeros_like(bias)
        state[f"{bn_name}.running_var"] = torch.full_like(bias, 1 - bn.eps)
        state[f"{bn_name}.num_batches_tracked"] = torch.tensor(0)
    state["classifier.weight"] = init["classifier.0.weight"]
    state["classifier.bias"] = init["classifier.0.bias"]
    model.load_state_dict(state, strict=True)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    torch.save(model.state_dict(), out_path)
    return model


def folded_bn(conv_name):
    prefix, _, leaf = conv_name.rpartition(".")
    if not prefix:
        return {"conv_stem": "bn1", "conv_head": "bn2"}[leaf]
    # blocks.0 is depthwise-separable: conv_dw, bn1, se, conv_pw, bn2
    pairs = {"conv_dw": "bn1", "conv_pw": "bn2"} if prefix.startswith("blocks.0.") else {"conv_pw": "bn1", "conv_dw": "bn2", "conv_pwl": "bn3"}
    return f"{prefix}.{pairs[leaf]}"


def pretrained_model():
    if not PRETRAINED.exists():
        convert_hsemotion(download(HSEMOTION_URL, HSEMOTION_ONNX), PRETRAINED)
    model = timm.create_model("tf_efficientnet_b0", num_classes=len(AFFECTNET), pretrained=False)
    model.load_state_dict(torch.load(PRETRAINED, map_location="cpu", weights_only=True))
    return model.eval()


def mood_model(checkpoint):
    model = timm.create_model("tf_efficientnet_b0", num_classes=len(MOODS), pretrained=False)
    model.load_state_dict(torch.load(checkpoint, map_location="cpu", weights_only=True)["state_dict"])
    return model.eval()


def to_tensor(image):
    array = np.asarray(image.convert("RGB").resize((IMG_SIZE, IMG_SIZE), Image.BILINEAR), dtype=np.float32) / 255.0
    array = (array - np.array(MEAN, dtype=np.float32)) / np.array(STD, dtype=np.float32)
    return torch.from_numpy(array.transpose(2, 0, 1).copy())


def affectnet_to_mood(probs):
    out = torch.zeros(probs.shape[0], len(MOODS))
    for i, name in enumerate(AFFECTNET):
        out[:, MOODS.index(AFFECTNET_TO_MOOD[name])] += probs[:, i]
    return out


def read_crops(crops_dir):
    with open(crops_dir / "crops.csv", newline="", encoding="utf-8") as f:
        rows = [r for r in csv.DictReader(f) if r["status"] == "ok"]
    return [{"path": crops_dir / r["crop"], "session": r["session"], "label": MOODS.index(r["label"])} for r in rows]
