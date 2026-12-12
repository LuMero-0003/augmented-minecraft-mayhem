"""모드 효과음 합성기(절차적 합성). 결과는 build/sfx_synth/<이름>.ogg (후보용, 자동 반영 안 함).

현재 모드 효과음은 sounds.json에서 바닐라 이벤트를 가리킨다(2026-12-10 결정). 전용 소리가 필요해지면
고른 .ogg를 assets/mayhem/sounds/ 에 넣고 sounds.json 해당 항목만 손으로 바꾼다.

- 위치 소리(스킬)는 거리 감쇠가 되도록 반드시 모노로 만든다.
- 실행: <venv>/python tools/gen_sounds.py   (numpy, soundfile 필요. mod 폴더 기준)
"""
import json
import os

import numpy as np
import soundfile as sf

SR = 44100
ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "mayhem")
OUT = os.path.join(os.path.dirname(__file__), "..", "build", "sfx_synth")
rng = np.random.default_rng(7)


def t(sec):
    return np.arange(int(SR * sec)) / SR


def env(n, attack, release, curve=3.0):
    """attack/release 초. 지수 감쇠 포락선."""
    x = np.arange(n) / SR
    a = np.clip(x / max(attack, 1e-4), 0, 1)
    r = np.exp(-curve * x / max(release, 1e-4))
    return a * r


def noise(n):
    return rng.uniform(-1, 1, n)


def bandpass(x, lo, hi):
    spec = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1 / SR)
    spec[(f < lo) | (f > hi)] = 0
    return np.fft.irfft(spec, len(x))


def sweep_filter(x, f0, f1, width=0.6, chunks=48):
    """시간에 따라 중심 주파수가 f0→f1로 움직이는 대역 통과(청크 단위, 겹쳐 더하기)."""
    out = np.zeros_like(x)
    size = len(x) // chunks * 2
    hop = size // 2
    win = np.hanning(size)
    for i, start in enumerate(range(0, len(x) - size, hop)):
        k = start / max(1, len(x) - size)
        fc = f0 * (f1 / f0) ** k
        seg = bandpass(x[start:start + size] * win, fc * (1 - width), fc * (1 + width))
        out[start:start + size] += seg
    return out


def sine(freq, n, phase=0.0):
    """freq는 상수 또는 배열(주파수 변화)."""
    f = np.broadcast_to(np.asarray(freq, dtype=float), (n,))
    return np.sin(2 * np.pi * np.cumsum(f) / SR + phase)


def reverb(x, seconds=0.8, mix=0.25):
    ir = noise(int(SR * seconds)) * np.exp(-6 * np.arange(int(SR * seconds)) / (SR * seconds))
    ir[0] = 1
    n = len(x) + len(ir)
    wet = np.fft.irfft(np.fft.rfft(x, n) * np.fft.rfft(ir / np.abs(ir).sum() * 8, n), n)[: len(x) + len(ir) // 2]
    dry = np.concatenate([x, np.zeros(len(wet) - len(x))])
    return dry * (1 - mix) + wet * mix


def finish(x, peak=0.89):
    x = x - np.mean(x)
    fade = min(len(x), int(SR * 0.01))
    x[-fade:] *= np.linspace(1, 0, fade)
    m = np.max(np.abs(x))
    return x / m * peak if m > 0 else x


# ---------- 스킬 ----------
def dash():
    n = int(SR * 0.55)
    whoosh = sweep_filter(noise(n), 350, 2600, 0.5) * env(n, 0.06, 0.25, 2.5)
    thump = sine(np.linspace(110, 45, n), n) * env(n, 0.002, 0.08, 4)
    return reverb(whoosh * 1.2 + thump * 0.6, 0.4, 0.2)


def shockwave():
    n = int(SR * 1.6)
    boom = sine(90 * np.exp(-np.arange(n) / (SR * 0.35)) + 38, n) * env(n, 0.003, 0.9, 3)
    body = bandpass(noise(n), 30, 400) * env(n, 0.002, 0.6, 4)
    crack = bandpass(noise(n), 2500, 9000) * env(n, 0.0005, 0.04, 5)
    debris = sweep_filter(noise(n), 1800, 300, 0.5) * env(n, 0.05, 0.7, 3) * 0.4
    return reverb(np.tanh(1.8 * (boom * 1.0 + body * 1.2 + crack * 0.7 + debris)), 1.2, 0.3)


def berserk():
    n = int(SR * 1.3)
    x = np.arange(n) / SR
    f = 62 + 30 * np.clip(x / 0.5, 0, 1) + 4 * np.sin(2 * np.pi * 7 * x)
    saw = sum(sine(f * k, n) / k for k in range(1, 12))
    growl = np.tanh(3 * saw * (1 + 0.5 * sine(28, n)))
    rasp = bandpass(noise(n), 300, 2500) * 0.35
    shape = env(n, 0.15, 0.9, 2.2)
    rumble = sine(41, n) * env(n, 0.05, 1.0, 2) * 0.6
    return reverb((growl * 0.8 + rasp) * shape + rumble, 0.9, 0.3)


def lifesteal():
    n = int(SR * 0.6)
    x = np.arange(n) / SR
    tone = sine(np.linspace(950, 420, n) + 60 * np.sin(2 * np.pi * 18 * x), n) * env(n, 0.005, 0.35, 3)
    squelch = sweep_filter(noise(n), 1600, 250, 0.4) * env(n, 0.01, 0.15, 3) * 0.8
    pulse = sine(70, n) * env(n, 0.002, 0.12, 4) * 0.7
    return reverb(tone * 0.7 + squelch + pulse, 0.6, 0.3)


def second_wind():
    n = int(SR * 1.8)
    out = np.zeros(n)
    for i, freq in enumerate([523.25, 659.25, 783.99, 1046.5, 1318.5]):
        start = int(SR * 0.09 * i)
        m = n - start
        out[start:] += (sine(freq, m) + 0.3 * sine(freq * 2.01, m)) * env(m, 0.01, 0.9, 3)
    breath = sweep_filter(noise(n), 300, 3000, 0.5) * env(n, 0.3, 0.8, 2) * 0.5
    heart = np.zeros(n)
    for beat in (0.0, 0.28):
        s = int(SR * beat)
        heart[s:s + int(SR * 0.15)] += sine(55, int(SR * 0.15)) * env(int(SR * 0.15), 0.003, 0.05, 4)
    return reverb(out * 0.5 + breath + heart * 1.2, 1.3, 0.35)


def frenzy():
    n = int(SR * 0.7)
    out = np.zeros(n)
    for i, freq in enumerate([440, 587, 740, 988]):
        s = int(SR * 0.055 * i)
        m = n - s
        sq = np.sign(sine(freq, m)) * 0.5 + sine(freq * 2, m) * 0.5
        out[s:] += sq * env(m, 0.002, 0.18, 3)
    zap = bandpass(noise(n), 3000, 12000) * (rng.uniform(0, 1, n) > 0.92) * env(n, 0.001, 0.25, 3)
    return reverb(np.tanh(out * 0.6 + zap * 1.5), 0.5, 0.25)


# ---------- UI ----------
def cooldown_ready():
    n = int(SR * 0.5)
    bell = sum(sine(1320 * r, n) * a for r, a in [(1, 1), (2.76, 0.4), (5.4, 0.2)]) * env(n, 0.002, 0.35, 4)
    return reverb(bell, 0.5, 0.25)


def skill_denied():
    n = int(SR * 0.2)
    buzz = np.sign(sine(130, n)) * env(n, 0.002, 0.15, 3)
    return bandpass(buzz, 60, 1200)


# 아수라장 치명타(2026-12-12): ① 높고 밝은 금속성 "칭"(비조화 배음, 0.05초 안 감쇠) ② 짧은 베기 "샥"(고역 노이즈가 아래로 쓸림)
# ③ 낮은 "쿵"(80→50Hz). 잔향 없이 0.35초.
def crit():
    n = int(SR * 0.35)
    x = np.arange(n) / SR
    ting = sum(a * sine(f, n) for f, a in ((3150, 1.0), (4720, 0.6), (6890, 0.35), (8300, 0.2))) * env(n, 0.0005, 0.07, 4)
    slash = sweep_filter(noise(n), 7000, 1800, 0.5) * env(n, 0.004, 0.06, 4)
    thud = sine(np.linspace(85, 48, n), n) * env(n, 0.002, 0.12, 4)
    click = bandpass(noise(n), 2000, 10000) * env(n, 0.0002, 0.008, 5)
    return np.tanh(1.6 * (ting * 0.45 + slash * 0.9 + thud * 1.0 + click * 0.6)) * (x < 0.35)


def crit_b():
    """B: 칭을 더 길고 맑게(종소리처럼 울림), 베기는 짧게, 쿵은 더 깊게."""
    n = int(SR * 0.4)
    ting = sum(a * sine(f, n) for f, a in ((2640, 1.0), (3960, 0.5), (5810, 0.4), (7920, 0.25))) * env(n, 0.0005, 0.14, 4)
    slash = sweep_filter(noise(n), 9000, 2500, 0.4) * env(n, 0.002, 0.035, 4)
    thud = sine(np.linspace(70, 40, n), n) * env(n, 0.002, 0.16, 4)
    body = bandpass(noise(n), 150, 900) * env(n, 0.001, 0.05, 4)
    return np.tanh(1.5 * (ting * 0.5 + slash * 0.8 + thud * 1.1 + body * 0.5))

SOUNDS = {
    "skill/dash": dash,
    "skill/shockwave": shockwave,
    "skill/berserk": berserk,
    "skill/lifesteal": lifesteal,
    "skill/second_wind": second_wind,
    "skill/frenzy": frenzy,
    "ui/cooldown_ready": cooldown_ready,
    "ui/skill_denied": skill_denied,
    "skill/crit": crit,
    "skill/crit_b": crit_b,
}


def main():
    for name, fn in SOUNDS.items():
        path = os.path.join(OUT, name + ".ogg")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        sf.write(path, finish(fn()).astype(np.float32), SR, format="OGG", subtype="VORBIS")
    print("wrote", len(SOUNDS), "sounds to", OUT)


if __name__ == "__main__":
    main()
