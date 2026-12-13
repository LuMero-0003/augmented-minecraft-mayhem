"""스킬 월드 이펙트 텍스처 4차(2026-12-14: 지진 균열 띠, 해일 물벽, 시간정지 돔·고리, 피의 마법 고리).

기존 텍스처는 다시 만들지 않는다. 실행(mod 폴더 기준, numpy·Pillow가 있는 Python): python tools/gen_fx_textures_d.py
가산 혼합 텍스처는 RGB에 세기를 미리 곱한다(알파 = 세기). .png.mcmeta 로 선형 필터(blur)를 켠다.
고리 텍스처(ring): 가로 = 둘레(반복), 세로 = 안쪽(0) → 바깥(1).
"""
import json
import math
import os

import numpy as np
from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "mayhem", "textures", "fx")
TAU = math.pi * 2
rng = np.random.default_rng(1214)


def save(name, rgb, alpha, clamp=False):
    img = np.dstack([np.clip(rgb, 0, 1), np.clip(alpha, 0, 1)])
    Image.fromarray((img * 255).round().astype(np.uint8), "RGBA").save(os.path.join(OUT, name))
    meta = {"texture": {"blur": True, "clamp": True}} if clamp else {"texture": {"blur": True}}
    with open(os.path.join(OUT, name + ".mcmeta"), "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(meta) + "\n")
    print("generated", name)


def additive(color, intensity):
    i = np.clip(intensity, 0, 1)
    return np.broadcast_to(np.asarray(color, dtype=float), i.shape + (3,)) * i[..., None], i


def smooth_noise(n, scale, seed):
    """1D 부드러운 노이즈(길이 n, 반복)"""
    r = np.random.default_rng(seed)
    x = np.arange(n) / n
    total = np.zeros(n)
    for o in range(4):
        f = scale * (2 ** o)
        total += (0.5 ** o) * np.sin(x * TAU * f + r.uniform(0, TAU))
    return total / 1.9


# ---------------------------------------------------------------- 지진 균열 띠(가로 = 폭, 세로 = 길이, 시작 → 끝)
W, H = 256, 1024
u = (np.arange(W) + 0.5) / W
v = (np.arange(H) + 0.5) / H
uu, vv = np.meshgrid(u, v)
center = 0.5 + 0.12 * smooth_noise(H, 3, 1)[:, None] + 0.04 * smooth_noise(H, 17, 2)[:, None]
d = np.abs(uu - center)
core = np.exp(-(d / 0.018) ** 2)
glow = np.exp(-(d / 0.09) ** 2) * 0.45
# 옆으로 갈라지는 잔금
branches = np.zeros_like(uu)
for i in range(18):
    y0 = rng.uniform(0.05, 0.95)
    side = rng.choice([-1, 1])
    length = rng.uniform(0.12, 0.3)
    t = np.clip((uu - center) * side / length, 0, 1)
    path = y0 + t * rng.uniform(-0.06, 0.06)
    branches += np.exp(-((vv - path) / 0.004) ** 2) * (1 - t) * (t > 0) * 0.8
floor = 0.06 * np.exp(-(d / 0.35) ** 2)
ends = np.clip(np.minimum(vv, 1 - vv) / 0.06, 0, 1)
intensity = np.clip(core + glow + branches + floor, 0, 1) * ends
hot = np.clip(core + branches * 0.6, 0, 1)
color = np.stack([1.0 * np.ones_like(uu), 0.45 + 0.35 * hot, 0.12 + 0.2 * hot], axis=-1)
rgb, a = color * intensity[..., None], intensity
save("quake_crack.png", rgb, a, clamp=True)

# ---------------------------------------------------------------- 해일 물벽(가로 = 폭 방향, 세로 = 아래(0) → 위(1))
W, H = 512, 256
u = (np.arange(W) + 0.5) / W
v = (np.arange(H) + 0.5) / H
uu, vv = np.meshgrid(u, v)
crest = 0.82 + 0.06 * np.sin(uu * TAU * 3 + 1.0) + 0.03 * np.sin(uu * TAU * 11)
body = np.clip((crest - vv) / crest, 0, 1)
streak = 0.5 + 0.5 * np.sin(uu * TAU * 24 + vv * 9 + np.sin(uu * TAU * 5) * 2)
foam = np.exp(-((vv - crest) / 0.035) ** 2)
intensity = np.clip(body ** 0.6 * (0.28 + 0.16 * streak) + foam * 0.9, 0, 1)
edge = np.clip(np.minimum(uu, 1 - uu) / 0.12, 0, 1)
intensity *= edge
white = np.clip(foam + 0.15 * streak * body, 0, 1)
color = np.stack([0.15 + 0.85 * white, 0.55 + 0.45 * white, 0.95 + 0.05 * white], axis=-1)
save("wave_wall.png", color * intensity[..., None], intensity, clamp=True)

# ---------------------------------------------------------------- 시간정지 돔(구에 감는 텍스처: 가로 = 둘레, 세로 = 위 → 아래)
W, H = 1024, 512
u = (np.arange(W) + 0.5) / W
v = (np.arange(H) + 0.5) / H
uu, vv = np.meshgrid(u, v)
meridian = np.exp(-((((uu * 24) % 1) - 0.5) / 0.04) ** 2)
parallel = np.exp(-((((vv * 12) % 1) - 0.5) / 0.05) ** 2)
grid = np.maximum(meridian, parallel) * 0.5
ticks = np.exp(-((((uu * 60) % 1) - 0.5) / 0.08) ** 2) * np.exp(-((vv - 0.5) / 0.03) ** 2)
rim = np.exp(-((vv - 0.5) / 0.08) ** 2) * 0.25
floor = 0.07
intensity = np.clip(grid + ticks * 0.8 + rim + floor, 0, 1) * 0.8
color = np.stack([0.55 + 0.3 * grid, 0.75 + 0.2 * grid, 1.0 * np.ones_like(uu)], axis=-1)
save("time_dome.png", color * intensity[..., None], intensity)

# ---------------------------------------------------------------- 시간정지 바닥 고리(시계 눈금)
W, H = 1024, 64
u = (np.arange(W) + 0.5) / W
v = (np.arange(H) + 0.5) / H
uu, vv = np.meshgrid(u, v)
band = np.exp(-((vv - 0.75) / 0.1) ** 2)
hour = np.exp(-((((uu * 12) % 1) - 0.5) / 0.02) ** 2) * np.clip((vv - 0.2) / 0.5, 0, 1)
minute = np.exp(-((((uu * 60) % 1) - 0.5) / 0.05) ** 2) * np.clip((vv - 0.5) / 0.3, 0, 1) * 0.5
inner_fill = 0.08 * vv
intensity = np.clip(band + hour + minute + inner_fill, 0, 1)
rgb, a = additive([0.7, 0.85, 1.0], intensity)
save("time_ring.png", rgb, a)

# ---------------------------------------------------------------- 피의 마법 고리(퍼지는 핏빛 파문)
W, H = 1024, 64
u = (np.arange(W) + 0.5) / W
v = (np.arange(H) + 0.5) / H
uu, vv = np.meshgrid(u, v)
wobble = 0.08 * np.sin(uu * TAU * 7) + 0.05 * np.sin(uu * TAU * 19 + 1)
edge = np.exp(-((vv - 0.8 - wobble * 0.3) / 0.09) ** 2)
drips = (0.5 + 0.5 * np.sin(uu * TAU * 31)) ** 6 * np.clip(1 - np.abs(vv - 0.55) / 0.35, 0, 1) * 0.6
fill = 0.12 * vv ** 2
intensity = np.clip(edge + drips + fill, 0, 1)
color = np.stack([np.ones_like(uu) * 0.85, 0.05 + 0.1 * edge, 0.05 + 0.05 * edge], axis=-1)
save("blood_ring.png", color * intensity[..., None], intensity)
