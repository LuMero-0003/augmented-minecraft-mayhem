"""불사조 알 텍스처 생성기 (픽셀 아트, 64x64, 좌우 이음매 없음).

phoenix_egg.png        = 껍질(불투명). U = 알 둘레 한 바퀴, V = 위 끝(0) → 아래 끝(63).
phoenix_egg_cracks.png = 가산 혼합 빛 층(검정 = 안 보임). 껍질의 균열과 같은 픽셀.
실행: python gen_phoenix_egg.py  (Pillow 필요)
"""
import math
import os
import random

from PIL import Image

W = H = 64
OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "mayhem", "textures", "entity")

# 껍질 팔레트: 어두운 진홍 → 주황 → 금
SHELL = [(58, 8, 10), (84, 14, 14), (112, 22, 16), (142, 36, 18), (176, 62, 22), (210, 104, 30), (236, 156, 52), (252, 206, 98)]


def wrap(x):
    return x % W


def flame_field(x, y):
    """둘레 방향으로 반복되는 위로 솟는 불꽃 무늬(0~1)."""
    a = x / W * 2 * math.pi
    v = y / H
    wave = math.sin(a * 3 + v * 9) * 0.5 + math.sin(a * 5 - v * 13 + 1.3) * 0.3 + math.sin(a * 2 + v * 4 + 2.1) * 0.2
    return wave * 0.5 + 0.5


def make_cracks(rng):
    cracks = set()

    def walk(x, y, length, drift):
        for _ in range(length):
            cracks.add((wrap(x), y))
            y += 1
            if y > 52:
                return
            r = rng.random()
            if r < 0.3 + drift:
                x += 1
            elif r < 0.6:
                x -= 1
            if rng.random() < 0.08 and length > 6:
                walk(x + rng.choice((-1, 1)), y, rng.randint(3, 7), rng.uniform(-0.15, 0.15))

    for i in range(6):
        start_x = int(i * W / 6 + rng.randint(-3, 3))
        walk(start_x, rng.randint(12, 20), rng.randint(18, 34), rng.uniform(-0.12, 0.12))
    return cracks


def main():
    rng = random.Random(20261213)
    cracks = make_cracks(rng)
    shell = Image.new("RGBA", (W, H))
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 255))
    speckles = {(rng.randrange(W), rng.randrange(8, 56)) for _ in range(70)}
    for y in range(H):
        v = y / (H - 1)
        for x in range(W):
            if y < 3:
                c = SHELL[5]  # 위 끝: 밝은 주황
            elif y > 60:
                c = SHELL[1]  # 아래 끝: 어두운 진홍
            else:
                f = flame_field(x, y)
                # 위쪽이 밝고 아래로 갈수록 어둡다
                base = 4.6 - v * 3.2 + (f - 0.5) * 3.4
                idx = max(0, min(len(SHELL) - 2, int(round(base))))
                c = SHELL[idx]
                if (x, y) in speckles:
                    c = SHELL[min(len(SHELL) - 1, idx + 3)]
            shell.putpixel((x, y), c + (255,))
    for (x, y) in cracks:
        shell.putpixel((x, y), (30, 4, 6, 255))
        glow.putpixel((x, y), (255, 236, 150, 255))
    # 균열 옆 1px 주황 번짐(가산 혼합이라 어두울수록 옅다)
    for (x, y) in cracks:
        for dx in (-1, 1):
            p = (wrap(x + dx), y)
            if p not in cracks:
                glow.putpixel(p, (120, 44, 6, 255))
                r, g, b, _ = shell.getpixel(p)
                shell.putpixel(p, (max(r - 24, 0), max(g - 12, 0), max(b - 6, 0), 255))
    os.makedirs(OUT, exist_ok=True)
    shell.save(os.path.join(OUT, "phoenix_egg.png"))
    glow.save(os.path.join(OUT, "phoenix_egg_cracks.png"))
    print("cracks", len(cracks))


if __name__ == "__main__":
    main()
