"""Synthesize 32-second licence-free SafeHands alert sounds (mono 16-bit PCM WAV).

Uses only the Python standard library.
Usage: python tools/make_sounds.py
"""
import math
import struct
import wave
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = ROOT / "app" / "src" / "main" / "res" / "raw"
SAMPLE_RATE = 11025
DURATION_S = 32.0


def write_wav(path: Path, samples: list[float]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SAMPLE_RATE)
        frames = bytearray()
        for s in samples:
            clamped = max(-1.0, min(1.0, s))
            frames += struct.pack("<h", int(clamped * 32767))
        wf.writeframes(bytes(frames))
    print(f"Wrote {path} ({len(samples) / SAMPLE_RATE:.1f}s)")


def make_warning() -> list[float]:
    n = int(SAMPLE_RATE * DURATION_S)
    out = []
    for i in range(n):
        t = i / SAMPLE_RATE
        cycle = t % 2.0
        if cycle < 0.35:
            env = math.sin(math.pi * cycle / 0.35) ** 0.7
            val = 0.65 * env * math.sin(2 * math.pi * 523.25 * t)
        elif 0.45 <= cycle < 0.85:
            u = cycle - 0.45
            env = math.sin(math.pi * u / 0.40) ** 0.7
            val = 0.65 * env * math.sin(2 * math.pi * 659.25 * t)
        else:
            val = 0.0
        out.append(val)
    return out


def make_danger() -> list[float]:
    n = int(SAMPLE_RATE * DURATION_S)
    out = []
    for i in range(n):
        t = i / SAMPLE_RATE
        cycle = t % 0.25
        if cycle < 0.14:
            freq = 880.0 if (int(t / 0.25) % 2 == 0) else 1100.0
            fade = min(1.0, cycle / 0.01, (0.14 - cycle) / 0.01)
            val = 0.75 * fade * math.sin(2 * math.pi * freq * t)
        else:
            val = 0.0
        out.append(val)
    return out


def make_catastrophe() -> list[float]:
    n = int(SAMPLE_RATE * DURATION_S)
    out = []
    phase = 0.0
    for i in range(n):
        t = i / SAMPLE_RATE
        sweep = 0.5 - 0.5 * math.cos(2 * math.pi * t / 1.2)
        freq = 650.0 + 700.0 * sweep
        phase += 2 * math.pi * freq / SAMPLE_RATE
        val = 0.82 * (0.85 * math.sin(phase) + 0.15 * math.sin(2 * phase))
        out.append(val)
    return out


def main() -> None:
    write_wav(OUT_DIR / "alert_warning.wav", make_warning())
    write_wav(OUT_DIR / "alert_danger.wav", make_danger())
    write_wav(OUT_DIR / "alert_catastrophe.wav", make_catastrophe())


if __name__ == "__main__":
    main()
