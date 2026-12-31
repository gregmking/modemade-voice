"""Writes the numbers in Silero VAD's 16 kHz model as SpeechDetector reads them: 32-bit little-endian floats, in the order below.

    pip install onnx
    python tools/silero-weights.py silero_vad_16k_op15.onnx app/src/main/resources/silero_vad_16k.bin

The model is src/silero_vad/data/silero_vad_16k_op15.onnx in https://github.com/snakers4/silero-vad at v6.3 (MIT).
"""
import hashlib
import sys

import onnx
from onnx import numpy_helper

MODEL = "59892301a48e373121ff29ef512598b4e5ff7ebba1a461e05d490fb3c21b354b"
ORDER = [
    "model.stft.forward_basis_buffer",
    *(f"model.encoder.{i}.reparam_conv.{part}" for i in range(4) for part in ("weight", "bias")),
    *(f"model.decoder.rnn.{part}" for part in ("weight_ih", "bias_ih", "weight_hh", "bias_hh")),
    "model.decoder.decoder.2.weight",
    "model.decoder.decoder.2.bias",
]

source, target = sys.argv[1:]
data = open(source, "rb").read()
if hashlib.sha256(data).hexdigest() != MODEL:
    sys.exit("Another version of the model: check that SpeechDetector still follows it, then change MODEL.")
weights = {w.name: numpy_helper.to_array(w) for w in onnx.load_from_string(data).graph.initializer}
if set(weights) != set(ORDER):
    sys.exit(f"Unexpected parts: {set(weights) ^ set(ORDER)}")
with open(target, "wb") as out:
    for name in ORDER:
        out.write(weights[name].astype("<f4").tobytes())
