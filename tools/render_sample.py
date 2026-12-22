#!/usr/bin/env python3
"""Renders the Pixel Studio sample animation (volcano) to an MP4 with Pillow + ffmpeg.

This is a DESKTOP TEST ARTIFACT. It mirrors the logic of samples/sample-volcano.html
in Python so we can produce a sample MP4 in this Linux environment. It is NOT the
Android app's output (the app renders the real HTML in a WebView and encodes with
MediaCodec/MediaMuxer).
"""
import math
import os
import subprocess
import sys

sys.path.insert(0, os.path.expanduser("~/pylib"))
from PIL import Image, ImageDraw  # noqa: E402
import imageio_ffmpeg  # noqa: E402

W, H = 180, 320
SCALE = 4  # 720x1280
FPS = 30
DURATION = 10.0

PAL = [
    "#0b0a14", "#1b1230", "#2d1b4e", "#4a2c6e",
    "#2b1a12", "#4a2c1c", "#6b3f26", "#8f5a34",
    "#3a3a4a", "#5a5a70", "#8a8aa0", "#c0c0d0",
    "#a01020", "#ff4a1c", "#ff9f1c", "#ffe066",
]

FONT = {
    "V": ["101", "101", "101", "101", "010"],
    "O": ["010", "101", "101", "101", "010"],
    "L": ["100", "100", "100", "100", "111"],
    "C": ["011", "100", "100", "100", "011"],
    "A": ["010", "101", "111", "101", "101"],
    "N": ["101", "111", "111", "101", "101"],
    "E": ["111", "100", "110", "100", "111"],
    "R": ["110", "101", "110", "101", "101"],
    "U": ["101", "101", "101", "101", "111"],
    "P": ["110", "101", "110", "100", "100"],
    "T": ["111", "010", "010", "010", "010"],
    "I": ["111", "010", "010", "010", "111"],
    " ": ["000", "000", "000", "000", "000"],
}


def hash01(n):
    v = math.sin(n * 127.1 + 311.7) * 43758.5453
    return v - math.floor(v)


def volcano_top(x):
    dx = abs(x - 90)
    if dx > 62:
        return 320
    return 230 - round((62 - dx) * 1.15)


def pressure_at(t):
    if t < 4:
        return 0.25 + 0.6 * (t / 4)
    if t < 8:
        return 1.0 - 0.75 * ((t - 4) / 4)
    return 0.25


def strength_at(t):
    if t < 4:
        return 0.1 + 0.15 * (t / 4)
    if t < 8:
        return math.sin(math.pi * ((t - 4) / 4)) * 0.9 + 0.1
    return 0.1 * (1 - (t - 8) / 2)


def caption_at(t):
    if t < 4:
        return "PRESSURE"
    if t < 8:
        return "ERUPTION"
    return "COOLING"


def render(t):
    img = Image.new("RGB", (W, H), PAL[0])
    d = ImageDraw.Draw(img)

    def px(x, y, w, h, c):
        iw, ih = int(round(w)), int(round(h))
        if iw <= 0 or ih <= 0:
            return
        x0, y0 = int(round(x)), int(round(y))
        d.rectangle([x0, y0, x0 + iw - 1, y0 + ih - 1], fill=c)

    def text(s, x, y, c, scale=1):
        for i, ch in enumerate(s):
            g = FONT.get(ch, FONT[" "])
            for r in range(5):
                for col in range(3):
                    if g[r][col] == "1":
                        px(x + (i * 4 + col) * scale, y + r * scale, scale, scale, c)

    # Sky
    for y in range(H):
        c = PAL[1] if y < 70 else (PAL[2] if y < 130 else PAL[3])
        px(0, y, W, 1, c)
    for i in range(26):
        sx = math.floor(hash01(i + 1) * W)
        sy = math.floor(hash01(i + 101) * 120)
        tw = 0.5 + 0.5 * math.sin(t * 2 + i)
        px(sx, sy, 1, 1, PAL[11] if tw > 0.6 else PAL[9])

    pressure = pressure_at(t)
    strength = strength_at(t)

    # Eruption particles
    for i in range(60):
        phase = (t * 0.9 + hash01(i + 31)) % 1
        if phase > strength:
            continue
        p = phase / max(0.001, strength)
        vx = (hash01(i + 55) - 0.5) * 90
        vy = 70 + hash01(i + 88) * 60
        x = 90 + vx * p
        y = 222 - vy * p + 70 * p * p
        size = 4 if p < 0.5 else 2
        c = PAL[15] if p < 0.25 else (PAL[14] if p < 0.5 else (PAL[13] if p < 0.75 else PAL[10]))
        if 0 <= x < W and 0 <= y < H:
            px(x, y, size, size, c)
    if strength > 0.4:
        for k in range(12):
            sp = (t * 2.2 + hash01(k + 200)) % 1
            ang = -math.pi / 2 + (hash01(k + 300) - 0.5) * 2.2
            sx = 90 + math.cos(ang) * 34 * sp
            sy = 224 + math.sin(ang) * 40 * sp + 30 * sp * sp
            px(sx, sy, 2, 2, PAL[14])

    # Mountain
    for x in range(14, 166, 2):
        top = volcano_top(x)
        if top >= 320:
            continue
        for y in range(top, 320, 2):
            layer = ((y - top) // 14) % 3
            c = PAL[8] if layer == 0 else (PAL[9] if layer == 1 else PAL[5])
            px(x, y, 2, 2, c)
    px(76, 228, 28, 4, PAL[4])
    px(80, 224, 20, 4, PAL[6])
    px(86, 236, 8, 70, PAL[4])
    px(88, 236 + (1 - pressure) * 70, 4, pressure * 70, PAL[15] if pressure > 0.85 else PAL[13])
    px(70, 300, 40, 16, PAL[4])
    px(74, 303, 32, 10, PAL[14] if pressure > 0.85 else PAL[12])
    for b in range(4):
        bx = 78 + math.floor(hash01(b + 7) * 24)
        by = 307 - ((t * 14 + b * 5) % 8)
        px(bx, by, 2, 2, PAL[15])
    px(0, 310, W, 10, PAL[5])
    px(0, 316, W, 4, PAL[4])

    # Lava flow
    flow = min(1.0, (strength - 0.5) * 2) if strength > 0.5 else 0.0
    if flow > 0:
        s = 0.0
        while s < 40 * flow:
            fx = 96 + s * 1.2
            ft = volcano_top(fx)
            if ft < 320:
                px(fx, ft, 2, 4, PAL[14] if (int(s) + math.floor(t * 6)) % 5 == 0 else PAL[13])
            s += 1

    # HUD
    px(0, 0, W, 14, PAL[0])
    text(caption_at(t), 6, 4, PAL[15], 1)
    px(0, 317, W, 3, PAL[0])
    px(0, 317, round(W * min(1.0, t / DURATION)), 3, PAL[14])
    px(6, 30, 6, 60, PAL[0])
    px(7, 31 + round(58 * (1 - pressure)), 4, round(58 * pressure), PAL[13] if pressure > 0.85 else PAL[12])

    return img.resize((W * SCALE, H * SCALE), Image.NEAREST)


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else "samples/sample-volcano.mp4"
    ffmpeg = imageio_ffmpeg.get_ffmpeg_exe()
    os.makedirs(os.path.dirname(out), exist_ok=True)
    cmd = [
        ffmpeg, "-y", "-loglevel", "error",
        "-f", "rawvideo", "-pix_fmt", "rgb24",
        "-s", f"{W * SCALE}x{H * SCALE}", "-r", str(FPS), "-i", "-",
        "-c:v", "libx264", "-preset", "medium", "-crf", "20",
        "-pix_fmt", "yuv420p", "-movflags", "+faststart",
        "-an", out,
    ]
    proc = subprocess.Popen(cmd, stdin=subprocess.PIPE)
    total = int(DURATION * FPS)
    for i in range(total):
        img = render(i / FPS)
        proc.stdin.write(img.tobytes())
    proc.stdin.close()
    rc = proc.wait()
    print("frames:", total, "ffmpeg exit:", rc, "out:", out)
    if rc != 0:
        sys.exit(rc)


if __name__ == "__main__":
    main()
