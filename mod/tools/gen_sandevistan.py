"""산데비스탄 활성화·해제 효과음 후보 합성(2026-12-13).

사용자가 지정한 원본 게임(사이버펑크 2077)의 time_dilation_sandevistan_enter/exit 소리의 스펙트로그램을 보고
층(layer) 구조를 옮겨 새로 합성한다. 원본 음원은 쓰지도 저장소에 넣지도 않는다.

원본 구조
- 활성화(enter): 0.1초부터 부풀어 0.2초에 넓은 대역의 쿵(타격) → 음높이가 110→55Hz로 내려가는 배음 많은 웅- 소리
  (배음 줄이 1kHz→500Hz로 미끄러져 내려감, 테이프가 느려지는 느낌) + 200Hz~3kHz 잡음 꼬리(1.5초에 사라짐) + 초저음,
  뒤로 갈수록 떨림(트레몰로).
- 해제(exit): 0.18초 쿵 → 100Hz~5kHz 거친 잡음·저음이 4번쯤 맥박처럼 부풀며 이어짐(배음은 살짝 올라감)
  → 끝에 밝게 차오르다 1.05초에 뚝 끊김.

실행(mod 폴더 기준, numpy·scipy·soundfile·Pillow가 있는 Python):
  python tools/gen_sandevistan.py                # 후보를 build/sfx_candidates/sandevistan/ 에 만들고 비교 페이지·스펙트로그램 생성
  python tools/gen_sandevistan.py --ref <폴더>    # 원본(분석용, enter.ogg·exit.ogg)도 비교 페이지·스펙트로그램에 같이 놓는다
  python tools/gen_sandevistan.py --tail <처음 해제음.ogg>  # 해제음 뒤에 붙인 후보(m)도 만든다
  python tools/gen_sandevistan.py --pick enter=s1 exit=m2   # 고른 후보를 게임 소리(sounds/ai/skill/sandevistan(_end).ogg)로 복사
"""
import argparse
import os
import shutil

import numpy as np
import soundfile as sf
from scipy import signal

SR = 44100
HERE = os.path.dirname(os.path.abspath(__file__))
CAND = os.path.join(HERE, "..", "build", "sfx_candidates", "sandevistan")
GAME = os.path.join(HERE, "..", "src", "main", "resources", "assets", "mayhem", "sounds", "ai", "skill")
TARGET = {"enter": "sandevistan", "exit": "sandevistan_end"}


def curve(points, t, log=False):
    xs = np.array([p[0] for p in points])
    ys = np.array([p[1] for p in points], dtype=float)
    if log:
        return np.exp(np.interp(t, xs, np.log(ys)))
    return np.interp(t, xs, ys)


def band(noise, lo, hi):
    sos = signal.butter(2, [lo, hi], btype="bandpass", fs=SR, output="sos")
    out = signal.sosfilt(sos, noise)
    return out / (np.abs(out).max() + 1e-9)


def sweep_lowpass(x, cutoff, steps=64):
    """시간에 따라 차단 주파수가 바뀌는 저역 통과(구간마다 필터 상태를 이어서)."""
    out = np.zeros_like(x)
    n = len(x)
    zi = None
    for i in range(steps):
        a, b = i * n // steps, (i + 1) * n // steps
        fc = float(np.clip(cutoff[(a + b) // 2], 60, SR / 2 - 500))
        sos = signal.butter(2, fc, fs=SR, output="sos")
        if zi is None:
            zi = np.zeros((sos.shape[0], 2))
        out[a:b], zi = signal.sosfilt(sos, x[a:b], zi=zi)
    return out


def buzz(pitch, harmonics=40, tilt=1.0):
    """배음이 많은 웅- 소리: 위상 누적 사인 합(톱니파에 가깝게, tilt로 높은 배음 세기 조절), 에일리어싱 방지."""
    phase = 2 * np.pi * np.cumsum(pitch) / SR
    out = np.zeros_like(pitch)
    for k in range(1, harmonics + 1):
        mask = (pitch * k) < SR / 2 - 1000
        out += mask * np.sin(k * phase + k * 0.7) / (k ** tilt)
    return out / (np.abs(out).max() + 1e-9)


def thump(t, at, rng, bright=1.0, kick=True):
    """넓은 대역 쿵: 짧은 잡음 터짐 + 150→45Hz로 떨어지는 킥."""
    dt = t - at
    on = dt >= 0
    env_noise = np.where(on, np.exp(-np.clip(dt, 0, None) / 0.018), 0) * np.clip((dt + 0.002) / 0.002, 0, 1)
    # 쿵 직전 0.1초 동안 차오르는 잡음(역재생처럼)
    pre = np.where((dt > -0.06) & (dt < 0), ((dt + 0.06) / 0.06) ** 4, 0) * 0.25
    noise = band(rng.normal(size=len(t)), 80, 8000) * (env_noise + pre) * 1.6 * bright
    kick_pitch = 45 + 105 * np.exp(-np.clip(dt, 0, None) / 0.03)
    kick_phase = 2 * np.pi * np.cumsum(np.where(on, kick_pitch, 0)) / SR
    kick_wave = np.sin(kick_phase) * np.where(on, np.exp(-np.clip(dt, 0, None) / 0.12), 0)
    return noise + (kick_wave if kick else 0)


def stairs(t, values, step, glide=0.012):
    """부드러운 곡선을 step초 간격 계단으로: 칸마다 시작 값을 유지하고 칸 사이만 glide초에 걸쳐 넘어간다(원본 활성화음의 계단식 하강)."""
    if step <= 0:
        return values
    held = values[(np.floor(t / step) * step * SR).astype(int).clip(0, len(values) - 1)]
    n = max(1, int(SR * glide))
    kernel = np.ones(n) / n
    return np.convolve(np.pad(held, (n, n), mode="edge"), kernel, mode="same")[n:-n]


def reverb(x, seconds, mix, rng):
    n = int(SR * seconds)
    ir = rng.normal(size=n) * np.exp(-np.arange(n) / (SR * seconds / 6))
    ir = signal.sosfilt(signal.butter(1, 3500, fs=SR, output="sos"), ir)
    # 잔향은 150Hz 위만(초저음까지 울리면 꼬리가 원본보다 길게 남는다)
    wet = signal.fftconvolve(signal.sosfilt(signal.butter(2, 150, btype="highpass", fs=SR, output="sos"), x), ir)[:len(x)]
    wet /= np.abs(wet).max() + 1e-9
    return x * (1 - mix) + wet * mix * np.abs(x).max()


def master(x):
    x = signal.sosfilt(signal.butter(2, 28, btype="highpass", fs=SR, output="sos"), x)
    x = np.tanh(x / (np.abs(x).max() + 1e-9) * 1.3) / np.tanh(1.3)
    return x / (np.abs(x).max() + 1e-9) * 0.92


def enter(v, seed):
    """v: 변형(밝기·배음·떨림·잔향)"""
    rng = np.random.default_rng(seed)
    t = np.arange(int(SR * 1.9)) / SR
    pitch = curve([(0, 100), (0.2, 112), (0.35, 96), (0.55, 72), (0.8, 58), (1.1, 53), (1.9, 50)], t, log=True)
    step = v.get("step", 0)
    pitch = np.where(t < 0.2, pitch, stairs(t - 0.2, pitch, step))
    amp = curve([(0, 0), (0.1, 0.12), (0.19, 0.5), (0.21, 1.0), (0.3, 0.8), (0.5, 0.6), (0.8, 0.42), (1.0, 0.3), (1.2, 0.15),
                 (1.4, 0.06), (1.65, 0.0), (1.9, 0)], t)
    # 떨림: 0.6초부터 커지는 12~16Hz 트레몰로
    trem_depth = curve([(0, 0), (0.55, 0), (0.85, v["trem"]), (1.9, v["trem"])], t)
    trem = 1 - trem_depth * (0.5 + 0.5 * np.sin(2 * np.pi * np.cumsum(curve([(0, 16), (1.9, 11)], t)) / SR))
    # 몸통: 배음이 적은 낮은 웅-
    tone = buzz(pitch, harmonics=v["harm"], tilt=v["tilt"])
    tone = sweep_lowpass(tone, curve([(0, 400), (0.2, 700), (1.0, 350), (1.9, 250)], t))
    # 쿵 뒤에 따로 떨어져 아래로 미끄러지는 몇 줄의 음(원본의 1kHz→500Hz 줄들): 줄마다 내려가는 비율이 조금 다르다
    # 줄마다 (시작 주파수, 세기, 끝 비율, 시작 초, 끝 초): 원본처럼 시작이 엇갈리고 반 초 남짓에 가파르게 내려간다
    partials = np.zeros_like(t)
    for i, (f0, gain, ratio, start, end) in enumerate(v["partials"]):
        drop = curve([(0, 1.0), (start, 1.0), (end, ratio), (1.9, ratio)], t, log=True)
        drop = np.where(t < start, drop, stairs(t - start, drop, step))
        wobble = 1 + 0.006 * np.sin(2 * np.pi * (5 + i) * t + i)
        env = curve([(0, 0), (start - 0.01, 0), (start + 0.04, 1.0), (end - 0.1, 0.7), (end + 0.05, 0), (1.9, 0)], t)
        partials += env * gain * np.sin(2 * np.pi * np.cumsum(f0 * drop * wobble) / SR + i)
    partials *= v["part_gain"]
    sub = np.sin(2 * np.pi * np.cumsum(pitch) / SR) + 0.5 * np.sin(np.pi * np.cumsum(pitch) / SR)
    # 잡음 꼬리(200~3kHz), 0.1초 앞에서 살짝 부풂
    noise = band(rng.normal(size=len(t)), 200, 3200)
    noise_env = curve([(0, 0), (0.1, 0.05), (0.2, 0.3), (0.3, 0.22), (0.7, 0.14), (1.2, 0.06), (1.6, 0.0), (1.9, 0)], t)
    x = amp * trem * (0.5 * tone + 0.9 * sub) + trem * partials + noise_env * noise * v["noise"]
    x += thump(t, 0.2, rng, v["bright"]) * v["thump"]
    return master(reverb(x, 0.9, v["verb"], rng))


def exit_(v, seed, tail=None):
    """tail: 뒤에 붙일 소리(처음 적용했던 해제음). 있으면 뚝 끊는 대신 v["join"] 방식으로 이어 붙인다."""
    rng = np.random.default_rng(seed)
    t = np.arange(int(SR * 1.35)) / SR
    pitch = curve([(0, 58), (0.2, 62), (0.5, 66), (0.8, 72), (1.05, 80), (1.35, 80)], t, log=True)
    # 4번 맥박치며 부풂
    pulse = curve([(0, 0.15), (0.12, 0.85), (0.22, 0.55), (0.33, 0.45), (0.48, 0.9), (0.58, 0.55), (0.68, 0.95), (0.78, 0.6),
                   (0.92, 1.0), (1.03, 0.9), (1.05, 0.0), (1.35, 0)], t)
    tone = buzz(pitch, harmonics=v["harm"], tilt=v["tilt"])
    tone = sweep_lowpass(tone, curve([(0, 350), (0.5, 450), (1.0, 600), (1.35, 600)], t))
    # 맥박과 함께 밝아지는 130·195Hz 줄, 0.5~0.85초에 600→700Hz로 살짝 오르는 옅은 줄
    lines = np.sin(2 * np.pi * np.cumsum(curve([(0, 128), (1.35, 136)], t)) / SR) \
        + 0.7 * np.sin(2 * np.pi * np.cumsum(curve([(0, 192), (1.35, 204)], t)) / SR)
    high_line = np.sin(2 * np.pi * np.cumsum(curve([(0, 600), (0.5, 600), (0.85, 700), (1.35, 700)], t)) / SR) \
        * curve([(0, 0), (0.45, 0), (0.6, 0.25), (0.85, 0.2), (0.9, 0), (1.35, 0)], t)
    sub = np.sin(2 * np.pi * np.cumsum(pitch) / SR) + 0.6 * np.sin(np.pi * np.cumsum(pitch) / SR)
    rumble = band(rng.normal(size=len(t)), 100, 5000)
    rumble_env = curve([(0, 0.1), (0.2, 0.45), (0.6, 0.5), (0.9, 0.65), (1.0, 0.9), (1.05, 0), (1.35, 0)], t)
    # 끝에 밝게 차오름(2~6kHz)
    rise = band(rng.normal(size=len(t)), 500, 8000) * curve([(0, 0), (0.85, 0), (0.97, 0.8), (1.045, 2.6), (1.051, 0), (1.35, 0)], t)
    # high_line(가운데 600→700Hz 순음)은 m4에서 이질적이라 뺀다(2026-12-13 요청, "high_line": 0)
    x = pulse * (0.5 * tone + 0.9 * sub + v["line_gain"] * lines) + v.get("high_line", 1.0) * high_line + rumble_env * rumble * v["noise"] \
        + rise * v["bright"] * v["rise_gain"]
    x += thump(t, 0.18, rng, v["bright"], v.get("kick", True)) * v["thump"]
    if tail is not None:
        return join_tail(x, t, tail, v["join"], rng, v)
    # 1.05초에 뚝 끊김(2ms). 끊긴 뒤에는 100~500Hz 잔향만 옅게(-30dB) 0.5초
    cut = np.clip((1.052 - t) / 0.002, 0, 1)
    dry = reverb(x, 0.5, v["verb"] * 0.5, rng) * cut
    tail_src = signal.sosfilt(signal.butter(4, [130, 500], btype="bandpass", fs=SR, output="sos"),
                             x * np.clip((t - 0.9) / 0.15, 0, 1) * cut)
    tail_src /= np.abs(tail_src).max() + 1e-9
    tail = reverb(tail_src, 0.6, 1.0, rng) * (1 - cut) * 0.035
    return master(dry + tail)


def join_tail(x, t, tail, join, rng, v):
    """해제음 몸통 x(1.05초 끊기 전) 뒤에 tail을 붙인다.
    join: "append" = 1.05초에 끊고 바로 이어 붙임 / "overlap" = 0.85초부터 몸통을 줄이며 tail을 겹침 /
          "pop" = 몸통을 0.9초부터 줄이고 tail의 마지막 펑이 1.3초에 오도록 겹침."""
    body = reverb(x, 0.5, v["verb"] * 0.5, rng)
    peak = int(np.argmax(np.abs(tail))) / SR
    if join == "append":
        start = 1.05
        body = body * np.clip((1.052 - t) / 0.002, 0, 1)
    elif join == "overlap":
        start = 0.85
        body = body * curve([(0, 1), (0.85, 1), (1.1, 0), (2.0, 0)], t)
    else:
        start = max(0.0, 1.3 - peak)
        body = body * curve([(0, 1), (0.9, 1), (1.25, 0), (2.0, 0)], t)
    n = int(SR * start) + len(tail)
    out = np.zeros(max(n, len(body)))
    out[:len(body)] += body / (np.abs(body).max() + 1e-9)
    gain = v.get("tail_gain", 0.8)
    fade_in = np.clip(np.arange(len(tail)) / (SR * 0.03), 0, 1)  # 붙는 자리 딸깍 방지
    out[int(SR * start):int(SR * start) + len(tail)] += tail / (np.abs(tail).max() + 1e-9) * gain * fade_in
    out = master(out)
    if v.get("head_pitch"):
        out = head_pitch(out, v["head_pitch"], v.get("head_len", 1.0))
    return out


def head_pitch(x, pitch, seconds, cross=0.03):
    """앞 seconds초만 게임 pitch처럼(재생 속도) 바꾸고 나머지와 cross초 교차 페이드로 잇는다(2026-12-13 해제 m4: 앞 1초 0.9)."""
    from fractions import Fraction
    fr = Fraction(pitch).limit_denominator(100)
    cut = int(SR * seconds)
    head = signal.resample_poly(x[:cut], fr.denominator, fr.numerator)
    rest = x[cut:]
    n = min(int(SR * cross), len(head), len(rest))
    w = np.linspace(0, np.pi / 2, n)
    joined = head[-n:] * np.cos(w) + rest[:n] * np.sin(w)
    return np.concatenate([head[:-n], joined, rest[n:]])


P_A = [(950, 0.6, 0.55, 0.3, 0.85), (700, 0.7, 0.55, 0.25, 0.9), (520, 0.8, 0.5, 0.35, 1.0), (400, 1.0, 0.5, 0.55, 1.05),
       (300, 0.9, 0.6, 0.45, 1.2), (230, 0.8, 0.8, 0.7, 1.3)]
P_B = [(1100, 0.5, 0.5, 0.28, 0.8), (800, 0.7, 0.55, 0.3, 0.95), (560, 0.9, 0.5, 0.4, 1.0), (420, 1.0, 0.5, 0.6, 1.05),
       (260, 0.8, 0.75, 0.65, 1.3)]
VARIANTS = [
    {"harm": 8, "tilt": 1.0, "bright": 1.0, "noise": 0.5, "trem": 0.35, "verb": 0.25, "partials": P_A, "part_gain": 0.18,
     "line_gain": 0.25, "rise_gain": 1.0, "thump": 2.0},
    {"harm": 10, "tilt": 0.9, "bright": 1.2, "noise": 0.6, "trem": 0.45, "verb": 0.35, "partials": P_A, "part_gain": 0.25,
     "line_gain": 0.35, "rise_gain": 1.4, "thump": 2.8},
    {"harm": 6, "tilt": 1.2, "bright": 0.9, "noise": 0.4, "trem": 0.25, "verb": 0.2, "partials": P_B, "part_gain": 0.15,
     "line_gain": 0.2, "rise_gain": 0.8, "thump": 1.6},
    {"harm": 8, "tilt": 1.0, "bright": 1.1, "noise": 0.8, "trem": 0.4, "verb": 0.4, "partials": P_B, "part_gain": 0.22,
     "line_gain": 0.3, "rise_gain": 1.2, "thump": 2.4},
]


# 2026-12-13 2차 요청: 활성화는 c1·c3를 계단식 하강으로(s1~s4), 해제는 c2에서 킥(쁘우움)을 빼고 처음 해제음을 이어 붙임(m1~m3)
ENTER_STEPPED = [dict(VARIANTS[0], step=0.09), dict(VARIANTS[0], step=0.13), dict(VARIANTS[2], step=0.09),
                 dict(VARIANTS[2], step=0.13)]
EXIT_JOINED = [dict(VARIANTS[1], kick=False, join="append"), dict(VARIANTS[1], kick=False, join="overlap"),
               dict(VARIANTS[1], kick=False, join="pop"), dict(VARIANTS[1], kick=False, join="pop", head_pitch=0.9, head_len=1.0, high_line=0.0)]


def spectrogram_png(path, items):
    """items: [(이름, 오디오, sr)] → 세로로 쌓은 로그 주파수 스펙트로그램(20Hz~8kHz)"""
    from PIL import Image, ImageDraw
    W, H = 760, 200
    tiles = []
    for label, a, sr in items:
        f, _, z = signal.stft(a, sr, nperseg=2048 if sr > 30000 else 1024, noverlap=(2048 if sr > 30000 else 1024) - int(sr * 0.004))
        s = 20 * np.log10(np.abs(z) + 1e-7)
        s = np.clip((s - s.max() + 80) / 80, 0, 1)
        ys = np.geomspace(20, 8000, H)[::-1]
        rows = np.array([s[np.argmin(np.abs(f - y))] for y in ys])
        cols = int(W * (len(a) / sr) / 2.0)  # 2초 = 가로 전체
        img = np.array(Image.fromarray((rows * 255).astype(np.uint8)).resize((max(1, cols), H)))
        canvas = np.zeros((H, W), np.uint8)
        canvas[:, :min(W, img.shape[1])] = img[:, :W]
        rgb = np.stack([canvas, (canvas * 0.6).astype(np.uint8), (255 - canvas) // 3], -1)
        im = Image.fromarray(rgb.astype(np.uint8))
        draw = ImageDraw.Draw(im)
        for hz in [50, 100, 200, 500, 1000, 2000, 5000]:
            y = int(np.argmin(np.abs(ys - hz)))
            draw.text((2, y - 6), str(hz), fill=(255, 255, 255))
        for sec in np.arange(0, 2.01, 0.25):
            x = int(sec / 2.0 * W)
            draw.line([(x, H - 6), (x, H)], fill=(255, 255, 255))
        draw.text((W - 160, 4), label, fill=(255, 255, 0))
        tiles.append(im)
    out = Image.new("RGB", (W, (H + 4) * len(tiles)))
    for i, im in enumerate(tiles):
        out.paste(im, (0, i * (H + 4)))
    out.save(path)


def distance(ref_audio, ref_sr, audio):
    """원본과의 차이: 16kHz로 맞춘 뒤 50ms·24개 로그 대역 dB(최대 기준 -60dB까지)의 평균 절대 차이. 낮을수록 비슷하다."""
    def bands(a, sr):
        a = signal.resample_poly(a, 16000, sr) if sr != 16000 else a
        f, _, z = signal.stft(a, 16000, nperseg=1024, noverlap=1024 - 800)
        edges = np.geomspace(30, 7000, 25)
        p = np.abs(z) ** 2
        b = np.array([p[(f >= lo) & (f < hi)].sum(0) for lo, hi in zip(edges[:-1], edges[1:])])
        db = 10 * np.log10(b + 1e-12)
        return np.clip(db - db.max(), -60, 0)
    x, y = bands(ref_audio, ref_sr), bands(audio, SR)
    n = max(x.shape[1], y.shape[1])
    x = np.pad(x, ((0, 0), (0, n - x.shape[1])), constant_values=-60)
    y = np.pad(y, ((0, 0), (0, n - y.shape[1])), constant_values=-60)
    return float(np.abs(x - y).mean())


def generate(ref, tail_path):
    os.makedirs(CAND, exist_ok=True)
    tail = None
    if tail_path:
        tail, tail_sr = sf.read(tail_path)
        if tail.ndim > 1:
            tail = tail.mean(1)
        if tail_sr != SR:
            tail = signal.resample_poly(tail, SR, tail_sr)
    sets = {
        "enter": [("s", ENTER_STEPPED, lambda v, seed: enter(v, seed)), ("c", VARIANTS, lambda v, seed: enter(v, seed))],
        "exit": ([("m", EXIT_JOINED, lambda v, seed: exit_(v, seed, tail))] if tail is not None else [])
        + [("c", VARIANTS, lambda v, seed: exit_(v, seed))],
    }
    rows = {"enter": [], "exit": []}
    for kind in ("enter", "exit"):
        items = []
        a = sr = None
        if ref:
            shutil.copy(os.path.join(ref, kind + ".ogg"), os.path.join(CAND, f"ref_{kind}.ogg"))
            a, sr = sf.read(os.path.join(ref, kind + ".ogg"))
            items.append(("원본(ref)", a, sr))
            rows[kind].append(("원본(분석용, 모드에 포함 안 됨)", f"ref_{kind}.ogg"))
        for prefix, variants, make in sets[kind]:
            for i, v in enumerate(variants, 1):
                cid = f"{prefix}{i}"
                audio = make(v, 100 + i if prefix != "s" else 100 + (1 if i <= 2 else 3))
                name = f"{kind}_{cid}.ogg"
                sf.write(os.path.join(CAND, name), audio.astype(np.float32), SR, format="OGG", subtype="VORBIS")
                items.append((cid, audio, SR))
                label = f"후보 {cid}"
                if ref:
                    d = distance(a, sr, audio)
                    label += f" (원본과 차이 {d:.1f}dB)"
                    print(f"  {kind} {cid}: distance {d:.2f} dB")
                rows[kind].append((label, name))
        spectrogram_png(os.path.join(CAND, f"{kind}_spec.png"), items)
        print("generated", kind)
    html = ['<!DOCTYPE html><html lang="ko"><meta charset="utf-8"><title>산데비스탄 후보</title>',
            '<body style="font-family:sans-serif;background:#111;color:#eee;padding:24px">',
            "<h2>산데비스탄 효과음 후보</h2><p>초저음이 많아 헤드폰·우퍼 권장. 고르면 <code>--pick enter=s1 exit=m2</code>.</p>",
            "<p>활성화 s = c1·c3를 계단식 하강으로(s1·s2 = c1 기반 0.09·0.13초 계단, s3·s4 = c3 기반). "
            "해제 m = c2에서 킥(쁘우움) 제거 + 처음 해제음의 되감기 스윕(끝 펑 없음) 이어 붙임(m1 = 끊고 바로, m2 = 0.85초부터 겹침, "
            "m3 = 스윕 끝이 1.3초, m4 = m3의 앞 1초만 피치 0.9, 가운데 600→700Hz 순음 제거).</p>"]
    for kind, title in (("enter", "활성화"), ("exit", "해제")):
        html.append(f"<h3>{title}</h3>")
        for label, src in rows[kind]:
            html.append(f'<p>{label} <audio controls src="{src}"></audio></p>')
        html.append(f'<img src="{kind}_spec.png" style="max-width:100%">')
    with open(os.path.join(CAND, "index.html"), "w", encoding="utf-8") as f:
        f.write("\n".join(html) + "</body></html>\n")
    print("page", os.path.join(CAND, "index.html"))


def pick(choices):
    for choice in choices:
        kind, cid = choice.split("=")
        shutil.copy(os.path.join(CAND, f"{kind}_{cid}.ogg"), os.path.join(GAME, TARGET[kind] + ".ogg"))
        print("picked", kind, cid, "->", TARGET[kind] + ".ogg")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--ref")
    # 처음 적용했던 해제음의 앞부분(AI 후보 sandevistan_c c3를 뒤집은 되감기 스윕). 끝의 저음 펑(쁘우움)은 넣지 않는다(2026-12-13 요청)
    parser.add_argument("--tail", help="해제음 뒤에 붙일 소리(되감기 스윕, 끝 펑 없음)")
    parser.add_argument("--pick", nargs="*")
    args = parser.parse_args()
    if args.pick:
        pick(args.pick)
    else:
        generate(args.ref, args.tail)