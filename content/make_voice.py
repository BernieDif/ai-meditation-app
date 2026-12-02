#!/usr/bin/env python3
"""Meditation voice pipeline: per-segment edge-tts + silence padding -> voice_full.m4a.
Resumable: skips already-synthesized segments."""
import asyncio, os, subprocess, sys
import edge_tts

VOICE = "zh-CN-XiaoxiaoNeural"
RATE = "-18%"
PITCH = "-4Hz"
# silence BEFORE each segment (ms); index-safe
SEG_MS = [4500, 3500, 3000, 2500, 2500, 3500, 3500, 3500, 3500, 3500, 3000, 3000, 3500, 4000]
OUT = os.path.expanduser("~/medapp/content/tts")
FF = "<conda>/lib/python3.14/site-packages/imageio_ffmpeg/binaries/ffmpeg-linux-x86_64-v9.0.2"

def segs():
    text = open(os.path.expanduser("~/medapp/content/script_segments.txt"), encoding="utf-8").read()
    return [s.strip() for s in text.split("###SEG###") if s.strip()]

def run_ff(args):
    subprocess.run([FF, "-y"] + args, check=True, capture_output=True)

async def main():
    os.makedirs(OUT, exist_ok=True)
    ss = segs()
    print(f"{len(ss)} segments", flush=True)
    parts = []
    for i, txt in enumerate(ss):
        mp3 = os.path.join(OUT, f"seg{i:02d}.mp3")
        if not (os.path.exists(mp3) and os.path.getsize(mp3) > 5000):
            done = False
            for a in range(3):
                try:
                    await asyncio.wait_for(
                        edge_tts.Communicate(txt, VOICE, rate=RATE, pitch=PITCH).save(mp3), timeout=120)
                    done = True
                    break
                except Exception as e:
                    print(f"seg{i:02d} retry{a}: {e}", flush=True)
                    await asyncio.sleep(3)
            if not done:
                sys.exit(f"seg{i:02d} failed")
        wav = os.path.join(OUT, f"seg{i:02d}.wav")
        if not os.path.exists(wav):
            run_ff(["-i", mp3, "-ar", "44100", "-ac", "2", "-c:a", "pcm_s16le", wav])
        pad = SEG_MS[i] if i < len(SEG_MS) else 3000
        sil = os.path.join(OUT, f"sil{i:02d}.wav")
        if not os.path.exists(sil):
            run_ff(["-f", "lavfi", "-i", "anullsrc=r=44100:cl=stereo", "-t", f"{pad/1000:.2f}",
                    "-c:a", "pcm_s16le", sil])
        parts += [sil, wav]
        print(f"seg{i:02d} ok", flush=True)
    # trailing silence 6s
    tail = os.path.join(OUT, "sil_tail.wav")
    if not os.path.exists(tail):
        run_ff(["-f", "lavfi", "-i", "anullsrc=r=44100:cl=stereo", "-t", "6", "-c:a", "pcm_s16le", tail])
    parts.append(tail)
    listf = os.path.join(OUT, "concat.txt")
    with open(listf, "w") as f:
        for p in parts:
            f.write(f"file '{p}'\n")
    out_m4a = os.path.join(OUT, "voice_full.m4a")
    run_ff(["-f", "concat", "-safe", "0", "-i", listf, "-c:a", "aac", "-b:a", "112k", out_m4a])
    r = subprocess.run([FF, "-i", out_m4a], capture_output=True, text=True)
    dur = [l.strip() for l in r.stderr.splitlines() if "Duration" in l]
    print("VOICE_DONE", os.path.getsize(out_m4a), dur, flush=True)

asyncio.run(main())
