"""스킬 월드 이펙트 텍스처 3차(2026-12-13: 중력장 블랙홀·우주, 산데비스탄 잔상, 광역 강타).

기존 텍스처(gen_fx_textures.ps1, gen_fx_textures_b.ps1)는 다시 만들지 않는다.
실행(mod 폴더 기준, numpy·Pillow가 있는 Python): python tools/gen_fx_textures_c.py
가산 혼합 텍스처는 RGB에 세기를 미리 곱한다(알파 = 세기). .png.mcmeta 로 선형 필터(blur)를 켠다.
"""
import json
import math
import os

import numpy as np
from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "mayhem", "textures", "fx")
TAU = math.pi * 2
rng = np.random.default_rng(1213)


def save(name, rgb, alpha, clamp=False):
    """rgb: HxWx3 (0~1, 이미 세기를 곱한 값), alpha: HxW (0~1)"""
    img = np.dstack([np.clip(rgb, 0, 1), np.clip(alpha, 0, 1)])
    Image.fromarray((img * 255).round().astype(np.uint8), "RGBA").save(os.path.join(OUT, name))
    meta = {"texture": {"blur": True, "clamp": True}} if clamp else {"texture": {"blur": True}}
    with open(os.path.join(OUT, name + ".mcmeta"), "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(meta) + "\n")
    print("generated", name)


def additive(color, intensity):
    """color: HxWx3 (0~1), intensity: HxW → 미리 곱한 rgb, 알파"""
    i = np.clip(intensity, 0, 1)
    return color * i[..., None], i


def wave_noise(p, octaves, seed):
    """3D 좌표 p(...x3)에서 무작위 방향 사인파 합(부드럽고 이음새 없는 노이즈, -1~1 근처)."""
    r = np.random.default_rng(seed)
    total = np.zeros(p.shape[:-1])
    amp_sum = 0.0
    for o in range(octaves):
        freq = 1.6 * (2.0 ** o)
        amp = 0.55 ** o
        for _ in range(6):
            d = r.normal(size=3)
            d /= np.linalg.norm(d)
            total += amp * np.sin((p @ d) * freq * TAU / 2 + r.uniform(0, TAU))
            amp_sum += amp
    return total / amp_sum * 2.2


# ---------------------------------------------------------------- 우주(구에 감는 텍스처: 가로 = 둘레, 세로 = 위→아래)
W, H = 1024, 512
u = (np.arange(W) + 0.5) / W
v = (np.arange(H) + 0.5) / H
uu, vv = np.meshgrid(u, v)
polar = vv * math.pi
pts = np.stack([np.cos(uu * TAU) * np.sin(polar), np.cos(polar), np.sin(uu * TAU) * np.sin(polar)], axis=-1)
neb1 = wave_noise(pts, 4, 1)
neb2 = wave_noise(pts * 1.7 + 3.1, 4, 2)
cloud = np.clip(neb1 * 0.6 + 0.35, 0, 1) ** 2
wisps = np.clip(neb2 * 0.7 + 0.1, 0, 1) ** 3
deep = np.array([0.18, 0.06, 0.42])   # 짙은 보라
cyan = np.array([0.15, 0.55, 1.0])    # 푸른 성운
pink = np.array([0.95, 0.35, 0.85])   # 분홍 가스
color = deep[None, None] * 1.0 + cyan[None, None] * cloud[..., None] * 0.9 + pink[None, None] * wisps[..., None] * 0.8
intensity = 0.16 + cloud * 0.42 + wisps * 0.35
# 별: 드문드문 밝은 점(크기 1~2px), 일부는 큰 별
stars = np.zeros((H, W))
for _ in range(900):
    x, y = rng.integers(0, W), rng.integers(0, H)
    size = rng.choice([0.6, 0.9, 1.6], p=[0.7, 0.25, 0.05])
    b = rng.uniform(0.5, 1.0)
    ys, xs = np.ogrid[-3:4, -3:4]
    blob = b * np.exp(-(xs ** 2 + ys ** 2) / (2 * size ** 2))
    y0, y1 = max(0, y - 3), min(H, y + 4)
    x0, x1 = max(0, x - 3), min(W, x + 4)
    stars[y0:y1, x0:x1] = np.maximum(stars[y0:y1, x0:x1], blob[(y0 - y + 3):(y1 - y + 3), (x0 - x + 3):(x1 - x + 3)])
color = color * (1 - stars[..., None]) + np.array([0.9, 0.95, 1.0])[None, None] * stars[..., None]
intensity = np.maximum(intensity, stars)
rgb, a = additive(np.clip(color, 0, 1), intensity)
save("cosmos.png", rgb, a)
# 반투명(알파 혼합)용: 낮에도 우주처럼 보이게 배경을 어둡게 덮는다. 색은 미리 곱하지 않고, 별은 불투명
dark = deep[None, None] * 0.35 + cyan[None, None] * cloud[..., None] * 0.55 + pink[None, None] * wisps[..., None] * 0.5
dark = dark * (1 - stars[..., None]) + np.array([0.95, 0.97, 1.0])[None, None] * stars[..., None]
save("cosmos_dark.png", np.clip(dark, 0, 1), np.clip(0.55 + cloud * 0.2 + wisps * 0.15 + stars, 0, 1))

# ---------------------------------------------------------------- 강착 원반(가로 = 둘레, 세로 0 안쪽 → 1 바깥)
W, H = 1024, 96
uu, vv = np.meshgrid((np.arange(W) + 0.5) / W, (np.arange(H) + 0.5) / H)
streaks = 0.5 + 0.5 * np.sin(uu * TAU * 7 + vv * 9) * np.sin(uu * TAU * 13 - vv * 5 + 1.3)
inner_edge = np.exp(-((vv - 0.12) / 0.07) ** 2)
body = np.clip(1 - vv, 0, 1) ** 1.6 * (0.45 + 0.55 * streaks)
intensity = np.clip(inner_edge * 0.9 + body * 0.75, 0, 1) * np.clip(vv / 0.05, 0, 1)
hot = np.array([1.0, 0.92, 0.85])
warm = np.array([1.0, 0.55, 0.25])
violet = np.array([0.55, 0.25, 1.0])
t = np.clip(vv * 1.4, 0, 1)[..., None]
color = np.where(t < 0.4, hot + (warm - hot) * (t / 0.4), warm + (violet - warm) * ((t - 0.4) / 0.6))
rgb, a = additive(color, intensity)
save("accretion.png", rgb, a)

# ---------------------------------------------------------------- 블랙홀 핵(불투명 검정, entityCutout으로 그린다)
core = np.zeros((16, 16, 3))
save("hole_core.png", core, np.ones((16, 16)))

# ---------------------------------------------------------------- 광자 고리 + 빛 번짐(카메라를 향한 판, 가운데는 비움)
N = 512
ys, xs = np.mgrid[0:N, 0:N]
px = (xs + 0.5) / N * 2 - 1
py = (ys + 0.5) / N * 2 - 1
r = np.sqrt(px ** 2 + py ** 2)
ang = np.arctan2(py, px)
ring = np.exp(-((r - 0.36) / 0.025) ** 2) * (0.85 + 0.15 * np.sin(ang * 3))
halo = np.exp(-((r - 0.36) / 0.22) ** 2) * 0.45
lensing = np.exp(-((r - 0.5) / 0.12) ** 2) * 0.18 * (0.6 + 0.4 * np.sin(ang * 5 + r * 8))
intensity = np.clip(ring + halo + lensing, 0, 1) * np.clip((1 - r) / 0.15, 0, 1) * (r > 0.3)
color = np.stack([np.full_like(r, 0.85), 0.6 + 0.35 * ring, np.full_like(r, 1.0)], axis=-1)
rgb, a = additive(np.clip(color, 0, 1), intensity)
save("hole_glow.png", rgb, a, clamp=True)

# ---------------------------------------------------------------- 빨려 드는 별빛 줄기(가로 = 길이, 오른쪽이 머리)
W, H = 128, 16
uu, vv = np.meshgrid((np.arange(W) + 0.5) / W, (np.arange(H) + 0.5) / H)
intensity = uu ** 2.2 * np.exp(-((vv - 0.5) / 0.18) ** 2)
intensity *= np.clip((1 - uu) / 0.04, 0, 1)
color = np.stack([0.75 + 0.25 * uu, 0.7 + 0.3 * uu, np.ones_like(uu)], axis=-1)
rgb, a = additive(color, intensity)
save("star_streak.png", rgb, a, clamp=True)

# ---------------------------------------------------------------- 산데비스탄 잔상: 마인크래프트 사람 형상(앞모습) 청록 실루엣
# 픽셀 단위 원본 비율(가로 16 × 세로 32): 머리 8×8, 몸 8×12, 팔 4×12, 다리 4×12. 테두리가 밝고 안은 옅게 + 가로 주사선.
S = 12
W, H = 16 * S + 2 * S, 32 * S + 2 * S
mask = np.zeros((H, W))
edge = np.zeros((H, W))
from PIL import ImageFilter
def box(x0, y0, w, h):
    # 부위마다 따로 테두리를 그려 팔·몸·다리가 구분되게 한다
    part = np.zeros((H, W))
    part[S + y0 * S:S + (y0 + h) * S, S + x0 * S:S + (x0 + w) * S] = 1
    blur = np.asarray(Image.fromarray((part * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(S * 0.3))) / 255.0
    edge[:] = np.maximum(edge, np.clip(part * (1 - blur) * 3.2, 0, 1))
    mask[:] = np.maximum(mask, part)
box(4, 0, 8, 8)      # 머리
box(4, 8, 8, 12)     # 몸
box(0, 8, 4, 12)     # 오른팔
box(12, 8, 4, 12)    # 왼팔
box(4, 20, 4, 12)    # 오른다리
box(8, 20, 4, 12)    # 왼다리
glow = np.asarray(Image.fromarray((mask * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(S * 0.9))) / 255.0
scan = 0.82 + 0.18 * np.sin(np.arange(H)[:, None] / S * TAU * 2.0)
intensity = np.clip(mask * 0.32 * scan + edge * 0.75 + glow * (1 - mask) * 0.35, 0, 1)
teal = np.array([0.55, 1.0, 0.9])
color = np.broadcast_to(teal, (H, W, 3)) * (0.75 + 0.25 * edge[..., None])
rgb, a = additive(np.clip(color, 0, 1), intensity)
save("sandevistan_ghost.png", rgb, a, clamp=True)

# 입체 잔상(2026-12-13): 머리·몸·팔·다리 상자의 각 면에 붙이는 한 장. 테두리가 밝고 안은 옅게 + 가로 주사선
N = 128
yy, xx = np.mgrid[0:N, 0:N] / (N - 1)
d = np.minimum(np.minimum(xx, 1 - xx), np.minimum(yy, 1 - yy))  # 가장자리까지 거리(0~0.5)
rim = np.exp(-d / 0.045)
scan = 0.8 + 0.2 * np.sin(yy * TAU * 6)
intensity = np.clip(0.22 * scan + rim * 0.78, 0, 1)
color = np.broadcast_to(teal, (N, N, 3)) * (0.75 + 0.25 * rim[..., None])
rgb, a = additive(np.clip(color, 0, 1), intensity)
save("sandevistan_ghost_face.png", rgb, a, clamp=True)

# ---------------------------------------------------------------- 광역 강타: 휘두른 궤적 띠(가로 = 원호 머리 0 → 꼬리 1, 세로 0 안쪽 → 1 바깥)
W, H = 512, 64
uu, vv = np.meshgrid((np.arange(W) + 0.5) / W, (np.arange(H) + 0.5) / H)
blade = np.exp(-((vv - 0.72) / 0.07) ** 2)
trail = np.clip(vv, 0, 1) ** 1.5 * 0.55 * (0.8 + 0.2 * np.sin(uu * 40 + vv * 6))
intensity = np.clip(blade + trail, 0, 1) * np.clip((1 - vv) / 0.12, 0, 1)
white = np.array([1.0, 0.97, 0.92])
red = np.array([1.0, 0.35, 0.22])
k = (blade / np.maximum(0.001, blade + trail))[..., None]
color = red + (white - red) * k
rgb, a = additive(color, intensity)
save("cleave_arc.png", rgb, a, clamp=True)
