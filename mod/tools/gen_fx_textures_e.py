"""스킬 월드 이펙트 텍스처 5차(2026-12-17: 물 감옥 머리 물방울).

기존 텍스처는 다시 만들지 않는다. 실행(mod 폴더 기준, numpy·Pillow가 있는 Python): python tools/gen_fx_textures_e.py
구에 감는 텍스처: 가로 = 둘레(반복), 세로 = 위(0) → 아래(1).
water_orb: 반투명 물 + 물결 그물무늬 + 윗면 반사(알파 혼합 한 장. 가산 층을 따로 겹치면 먼저 그린 층의 깊이에 가려 구멍이 난다).
"""
import json
import math
import os

import numpy as np
from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "mayhem", "textures", "fx")
TAU = math.pi * 2
W, H = 512, 256


def save(name, rgb, alpha):
    img = np.dstack([np.clip(rgb, 0, 1), np.clip(alpha, 0, 1)])
    Image.fromarray((img * 255).round().astype(np.uint8), "RGBA").save(os.path.join(OUT, name))
    with open(os.path.join(OUT, name + ".mcmeta"), "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps({"texture": {"blur": True}}) + "\n")
    print("generated", name)


u = (np.arange(W) + 0.5) / W
v = (np.arange(H) + 0.5) / H
uu, vv = np.meshgrid(u, v)

# 가로로 이어지는 물결: 둘레 방향 주파수는 정수만 쓴다
warp_x = 0.35 * np.sin(TAU * (2 * uu + 1.3 * vv)) + 0.2 * np.sin(TAU * (3 * uu - 2.1 * vv) + 1.7)
warp_y = 0.35 * np.cos(TAU * (3 * uu + 0.9 * vv) + 0.6) + 0.2 * np.sin(TAU * (5 * uu + 1.4 * vv))
lines = np.zeros_like(uu)
for fx, fy, phase in ((4, 2.5, 0.0), (6, -3.5, 1.9), (-5, 4.5, 4.1)):
    lines += 1 - np.abs(np.sin(TAU / 2 * (fx * uu + fy * vv) + 2.2 * warp_x + 1.8 * warp_y + phase))
caustic = np.clip(lines / 3, 0, 1) ** 4
swell = 0.5 + 0.25 * warp_x + 0.25 * warp_y

deep = np.array([0.09, 0.32, 0.78])
light = np.array([0.32, 0.68, 0.98])
mix = np.clip(0.25 + 0.5 * swell + 0.35 * (1 - vv), 0, 1)[..., None]

top = np.exp(-((vv - 0.2) / 0.09) ** 2) * (0.5 + 0.5 * np.sin(TAU * 2 * uu + 1.1 * warp_y)) * 0.5
glow = np.clip(caustic * 0.9 + top + 0.05, 0, 1)
water = deep * (1 - mix) + light * mix
shine = (glow * 0.75)[..., None]
save("water_orb.png", water * (1 - shine) + np.array([0.82, 0.96, 1.0]) * shine, 0.5 + 0.14 * swell + 0.3 * glow)
