"""AI 효과음 후보(build/sfx_candidates, gen_sounds_ai.py)를 겹치거나 뒤집어 최종 효과음을 만든다(2026-12-13).

후보 하나로는 저음만 있거나 고음만 있는 경우가 많아, 사이버펑크 산데비스탄처럼 "깊은 쿵 + 디지털 고음"을 겹쳐 만든다.
실행(mod 폴더 기준, numpy·soundfile이 있는 Python): python tools/mix_sounds.py
결과: src/main/resources/assets/mayhem/sounds/ai/skill/<이름>.ogg (모노)
"""
import os

import numpy as np
import soundfile as sf

HERE = os.path.dirname(os.path.abspath(__file__))
CAND = os.path.join(HERE, "..", "build", "sfx_candidates", "skill")
OUT = os.path.join(HERE, "..", "src", "main", "resources", "assets", "mayhem", "sounds", "ai", "skill")


def load(name, n):
    audio, sr = sf.read(os.path.join(CAND, name, f"c{n}.ogg"))
    return audio.astype(np.float64), sr


def place(track, clip, at):
    end = at + len(clip)
    if end > len(track):
        track = np.concatenate([track, np.zeros(end - len(track))])
    track[at:end] += clip
    return track


def remove_tones(audio, sr, min_freq=1000.0, prominence_db=18.0):
    """계속 울리는 순음(귀 아픈 '삐-')을 찾아 좁은 노치 필터로 지운다(2026-12-13: 산데비스탄 2.5kHz).
    전체 평균 스펙트럼에서 min_freq 위의 봉우리 중 주변 중앙값보다 prominence_db 이상 큰 것을 지운다."""
    from scipy import signal
    freqs, power = signal.welch(audio, sr, nperseg=8192)
    db = 10 * np.log10(power + 1e-20)
    floor = signal.medfilt(db, 101)
    peaks, _ = signal.find_peaks(db - floor, height=prominence_db, distance=20)
    removed = []
    for p in peaks:
        f0 = freqs[p]
        if f0 < min_freq or f0 > sr / 2 - 200:
            continue
        b, a = signal.iirnotch(f0, Q=12, fs=sr)
        audio = signal.filtfilt(b, a, audio)
        removed.append(round(float(f0)))
    print("  removed tones (Hz):", removed)
    return audio


def sustain(clip, sr, start, end, seconds, cross=0.25, fade_out=0.35):
    """clip[start:end]초 구간을 같은 세기로 이어 붙여 seconds초 동안 끊기지 않는 소리로 만든다(등전력 교차 페이드)."""
    part = clip[int(sr * start):int(sr * end)]
    n = int(sr * cross)
    t = np.linspace(0, np.pi / 2, n)
    out = part.copy()
    while len(out) < sr * seconds:
        out = np.concatenate([out[:-n], out[-n:] * np.cos(t) + part[:n] * np.sin(t), part[n:]])
    out = out[:int(sr * seconds)]
    k = int(sr * fade_out)
    out[-k:] *= np.linspace(1, 0, k)
    return out


def audible(audio, sr, drive, sub_cut_db):
    """초저음(80Hz 아래)뿐인 소리를 일반 스피커에서도 들리게 한다(2026-12-13: 중력장 소리가 거의 안 들림).
    80~250Hz 대역을 tanh로 포화시켜 배음(160Hz~2kHz)을 만들어 섞고, 60Hz 아래를 sub_cut_db만큼 줄인다."""
    from scipy import signal
    low = signal.sosfilt(signal.butter(2, [30, 250], btype="bandpass", fs=sr, output="sos"), audio)
    low /= np.abs(low).max() + 1e-9
    harm = np.tanh(low * drive)
    harm = signal.sosfilt(signal.butter(2, [150, 2500], btype="bandpass", fs=sr, output="sos"), harm)
    harm /= np.abs(harm).max() + 1e-9
    sub = signal.sosfilt(signal.butter(2, 60, fs=sr, output="sos"), audio)
    out = audio - sub * (1 - 10 ** (-sub_cut_db / 20)) + harm * np.abs(audio).max() * 0.6
    return out


def finish(name, audio, sr, seconds=None):
    if seconds:
        audio = audio[: int(sr * seconds)]
    fade = min(len(audio) // 4, int(sr * 0.08))
    audio[-fade:] *= np.linspace(1, 0, fade)
    audio = audio / max(1e-6, np.abs(audio).max()) * 0.89
    os.makedirs(OUT, exist_ok=True)
    sf.write(os.path.join(OUT, name + ".ogg"), audio.astype(np.float32), sr, format="OGG", subtype="VORBIS")
    print("mixed", name, round(len(audio) / sr, 2), "s")


# 산데비스탄 시전·종료음은 tools/gen_sandevistan.py가 합성한다(2026-12-13, 원본 게임 소리 분석 기반).

# 중력장 시전: 서서히 부풀어 오르는 블랙홀(gravity_well_b c2) + 중음이 있는 공간 일그러짐(gravity_well c2)
swell, sr = load("gravity_well_b", 2)
warp, _ = load("gravity_well", 2)
# 2026-12-13: 초저음뿐이라 거의 안 들려서 세 소리 모두 audible(배음 중간 6, 초저음 -9dB, 후보 a2)을 거친다
finish("gravity_well", audible(place(swell * 0.9, warp * 0.7, 0)[:int(sr * 3.0)], sr, 6, 9), sr)

# 끌어당김: 끌어당기는 2.5초(ExtraSkills.GRAVITY_TICKS - GRAVITY_FORM_TICKS) 내내 끊기지 않게 세기가 고른 구간을 이어 붙인다
pull, sr = load("gravity_pull", 4)
finish("gravity_pull", audible(sustain(pull, sr, 0.1, 1.0, 2.6), sr, 6, 9), sr)
# 블랙홀 충돌
hit, sr = load("gravity_hit", 1)
finish("gravity_hit", audible(hit, sr, 6, 9), sr)
