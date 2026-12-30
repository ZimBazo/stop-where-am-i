"""Гул дросселя без исходных записей. Для пересборки нужен FFmpeg с libvorbis."""
from array import array
from math import sin, tau
from pathlib import Path
from random import Random
from tempfile import TemporaryDirectory
import os
import subprocess
import sys

RATE = 32_000
LENGTH = 8
OUTPUT = Path(__file__).resolve().parents[1] / "backrooms/src/main/resources/assets/swai_backrooms/sounds/lamp_hum.ogg"


def ballast():
    noise = Random(1847)
    fast = slow = 0.0
    for i in range(RATE * LENGTH):
        # В петле целое число циклов сети и медленных колебаний корпуса.
        t = tau * i / (RATE * LENGTH)
        phase = 60 * LENGTH * t + 0.07 * sin(3*t) + 0.02 * sin(13*t)
        hum = 0.22 * sin(phase) + sin(2*phase) + 0.39 * sin(4*phase - 0.9)
        rattle = (0.22 * sin(6*phase + 0.7) + 0.16 * sin(10*phase)
                  + 0.09 * sin(14*phase - 0.4) + 0.046 * sin(32*phase))
        # Тихий широкополосный шум. Только шум сводим к нулю на стыке.
        fast += 0.6 * (noise.uniform(-1, 1) - fast)
        slow += 0.15 * (fast - slow)
        edge = min(i, RATE * LENGTH - i)
        hiss = (fast - slow) * min(1.0, edge / (0.04 * RATE))
        flutter = 0.9 + 0.11 * sin(5*t) + 0.055 * sin(31*t) + 0.16 * sin(2*phase)
        yield 0.138 * (hum * (1 + 0.035 * sin(2*t)) + flutter * (rattle + 0.32 * hiss))


if __name__ == "__main__":
    samples = array("f", ballast())
    if sys.byteorder != "little":
        samples.byteswap()
    with TemporaryDirectory() as work:
        raw = Path(work) / "lamp.f32le"
        ogg = Path(work) / "lamp.ogg"
        raw.write_bytes(samples.tobytes())
        subprocess.run([
            os.environ.get("FFMPEG", "ffmpeg"), "-v", "error", "-f", "f32le",
            "-ar", str(RATE), "-ac", "1", "-i", raw, "-c:a", "libvorbis",
            "-q:a", "5", "-bitexact", ogg
        ], check=True)
        OUTPUT.parent.mkdir(parents=True, exist_ok=True)
        OUTPUT.write_bytes(ogg.read_bytes())
