"""Makes the sound for the tests, and what the original Silero VAD says about it: two seconds of vowels, and half a second of a room.

    pip install onnxruntime numpy
    python tools/test-voice.py silero_vad_16k_op15.onnx app/src/test/resources

The model is the one that tools/silero-weights.py takes.
"""
import sys

import numpy as np
import onnxruntime

RATE = 16000
model, folder = sys.argv[1:]


def vowels(seconds):
    """Pulses at the pitch of a voice, through the resonances of a mouth that opens and closes."""
    count = int(seconds * RATE)
    time = np.arange(count) / RATE
    phase = np.cumsum(120 * (1 + 0.1 * np.sin(2 * np.pi * 3 * time)) / RATE)
    pulses = np.diff(np.floor(phase), prepend=0)
    sound = np.zeros(count)
    for frequency, width in ((700, 90), (1200, 110), (2600, 160)):
        near = np.exp(-np.pi * width / RATE)
        turn = 2 * near * np.cos(2 * np.pi * frequency * (1 + 0.25 * np.sin(2 * np.pi * 4 * time)) / RATE)
        last = before = 0.0
        for i in range(count):
            last, before = pulses[i] + turn[i] * last - near * near * before, last
            sound[i] += last
    sound *= 0.6 + 0.4 * np.sin(2 * np.pi * 4 * time)
    return 0.3 * sound / np.abs(sound).max()


room = np.random.default_rng(1).normal(0, 0.0005, RATE // 2)
pcm = (np.concatenate([vowels(2), room]) * 32767).astype("<i2")
pcm.tofile(f"{folder}/voice.pcm")

session = onnxruntime.InferenceSession(model)
state, context = np.zeros((2, 1, 128), "f4"), np.zeros(64, "f4")
with open(f"{folder}/voice.txt", "w", newline="\n") as out:
    for start in range(0, len(pcm) - 511, 512):
        frame = pcm[start:start + 512].astype("f4") / 32768
        likely, state = session.run(None, {"input": np.concatenate([context, frame])[None], "state": state, "sr": np.array(RATE)})
        context = frame[-64:]
        out.write(f"{likely[0, 0]:.6f}\n")
