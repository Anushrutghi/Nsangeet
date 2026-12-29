"""Makes public/voice-1.bin, which the Android app uses to tell voices from music.

    pip install numpy onnx
    python3 scripts/build-voice.py vocals.fp16.onnx public/voice-1.bin

The input is the voice half of Spleeter's 2-stems network (Deezer, MIT licence), as ONNX. It is in
https://github.com/k2-fsa/sherpa-onnx/releases/download/source-separation-models/sherpa-onnx-spleeter-2stems-fp16.tar.bz2
Each number is kept as one byte, with one scale for everything that a filter gives. VoiceNet.kt reads it in this order.
After a change, give the file a new name and put its name and SHA-256 in VoiceFinding.kt.
"""
import sys

import numpy as np
import onnx
from onnx import numpy_helper

graph = onnx.load(sys.argv[1]).graph
weights = {i.name: numpy_helper.to_array(i).astype(np.float32) for i in graph.initializer}
same = {n.output[0]: n.input[0] for n in graph.node if n.op_type == "Identity"}


def get(name):
    return weights[same.get(name, name)]


def norm(name):
    """Batch normalization as one factor and one offset."""
    gain = get(name + ".weight") / np.sqrt(get(name + ".running_var") + 1e-3)
    return [gain, get(name + ".bias") - get(name + ".running_mean") * gain]


def small(w):
    scale = np.abs(w).max(axis=(1, 2, 3), keepdims=True) / 127
    scale[scale == 0] = 1
    return scale.ravel(), np.round(w / scale).astype(np.int8)


parts = []
for i in range(6):
    number = str(i) if i else ""
    scale, w = small(get(f"conv{number}.weight"))
    parts += [scale, get(f"conv{number}.bias")] + (norm(f"bn{number}") if i < 5 else []) + [w]
for i in range(1, 7):
    scale, w = small(get(f"up{i}.weight").transpose(1, 0, 2, 3))
    parts += [scale, get(f"up{i}.bias")] + norm(f"bn{i + 4}") + [w]
scale, w = small(get("up7.weight"))
parts += [scale, get("up7.bias"), w]

with open(sys.argv[2], "wb") as f:
    f.write(b"WUBZVOX1")
    for p in parts:
        f.write((p if p.dtype == np.int8 else p.astype("<f4")).tobytes())
