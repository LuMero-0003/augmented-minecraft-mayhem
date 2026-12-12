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


def finish(name, audio, sr, seconds=None):
    if seconds:
        audio = audio[: int(sr * seconds)]
    fade = min(len(audio) // 4, int(sr * 0.08))
    audio[-fade:] *= np.linspace(1, 0, fade)
    audio = audio / max(1e-6, np.abs(audio).max()) * 0.89
    os.makedirs(OUT, exist_ok=True)
    sf.write(os.path.join(OUT, name + ".ogg"), audio.astype(np.float32), sr, format="OGG", subtype="VORBIS")
    print("mixed", name, round(len(audio) / sr, 2), "s")


# 산데비스탄 시전: 깊은 저음 쿵(sandevistan c3) + 디지털 스윕·지직임(sandevistan_c c4)
bass, sr = load("sandevistan", 3)
glitch, _ = load("sandevistan_c", 4)
finish("sandevistan", place(bass * 0.85, glitch * 0.9, 0), sr, 2.5)

# 산데비스탄 종료: 뒤집은 디지털 스윕(되감기듯 빨려 들어감) 끝에 짧은 저음 펑(sandevistan_end c4)
rise, sr = load("sandevistan_c", 3)
rise = rise[::-1].copy()
pop, _ = load("sandevistan_end", 4)
pop_peak = int(np.argmax(np.abs(pop)))
finish("sandevistan_end", place(rise * 0.8, pop * 0.9, max(0, len(rise) - pop_peak)), sr)

# 중력장 시전: 서서히 부풀어 오르는 블랙홀(gravity_well_b c2) + 중음이 있는 공간 일그러짐(gravity_well c2)
swell, sr = load("gravity_well_b", 2)
warp, _ = load("gravity_well", 2)
finish("gravity_well", place(swell * 0.9, warp * 0.7, 0), sr, 3.0)

# 끌어당김(2.5초 동안 깔림), 블랙홀 충돌
pull, sr = load("gravity_pull", 4)
finish("gravity_pull", pull, sr)
hit, sr = load("gravity_hit", 1)
finish("gravity_hit", hit, sr)
