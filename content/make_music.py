#!/usr/bin/env python3
"""Seamless ambient meditation loop (procedural, royalty-free).
Am add9 detuned sine pads + slow shimmer + FFT-filtered rain noise + occasional singing-bowl bells.
Writes music_loop.wav (240 s, mono 44.1k)."""
import numpy as np, os, wave

SR = 44100
DUR = 240.0
N = int(SR * DUR)
rng = np.random.default_rng(42)

def nf(m):
    return 440.0 * 2 ** ((m - 69) / 12.0)

t = np.arange(N) / SR
out = np.zeros(N)

# pads: A2 drone + A3, E4, B4, C#5
for k, m in enumerate([45, 57, 64, 71, 85]):
    f = nf(m)
    for det in (-0.15, 0.0, 0.15):
        ph = rng.uniform(0, 2 * np.pi)
        cyc = 2 + k  # integer cycles over DUR -> seamless tremolo loop
        lfo = 0.5 + 0.5 * np.sin(2 * np.pi * cyc * t / DUR + ph)
        amp = 0.09 if m < 50 else 0.05
        sig = np.sin(2 * np.pi * f * (1 + det / 100.0) * t + ph) \
            + 0.35 * np.sin(2 * np.pi * 2 * f * t + ph * 1.7)
        out += amp * lfo * sig / 1.35

# slow sparse shimmer
for k, m in enumerate([88, 93, 95]):
    ph = rng.uniform(0, 2 * np.pi)
    cyc = 3 + k
    env = np.maximum(0, np.sin(2 * np.pi * cyc * t / DUR + ph)) ** 3
    out += 0.02 * env * np.sin(2 * np.pi * nf(m) * t)

# soft rain: pink-ish noise, FFT lowpass ~900 Hz, slow swell
noise = rng.standard_normal(N)
spec = np.fft.rfft(noise)
fr = np.fft.rfftfreq(N, 1.0 / SR)
H = 1.0 / (1.0 + (fr / 900.0) ** 2) / (1.0 + fr / 1800.0)
lp = np.fft.irfft(spec * H, N)
swell = 0.5 + 0.5 * np.sin(2 * np.pi * 4 * t / DUR + 1.3)
out += 0.05 * (0.4 + 0.6 * swell) * lp / (np.max(np.abs(lp)) + 1e-9)

def bell(freq, t0, dur_s, amp):
    i0 = int(t0 * SR); n = int(dur_s * SR)
    tt = np.arange(n) / SR
    env = np.exp(-tt / (dur_s / 6))
    s = np.sin(2 * np.pi * freq * tt) \
        + 0.5 * np.sin(2 * np.pi * freq * 2.713 * tt) \
        + 0.3 * np.sin(2 * np.pi * freq * 4.07 * tt)
    out[i0:i0 + n] += amp * env * s

for f0, t0 in [(220.0, 20), (261.6, 75), (196.0, 140), (293.7, 205)]:
    bell(f0, t0, 14.0, 0.05)

out = out / (np.max(np.abs(out)) + 1e-9) * 0.82
pcm = (out * 32767).astype(np.int16)
path = os.path.expanduser("~/medapp/content/music_loop.wav")
with wave.open(path, "w") as w:
    w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
    w.writeframes(pcm.tobytes())
print("MUSIC_DONE", path, os.path.getsize(path))
