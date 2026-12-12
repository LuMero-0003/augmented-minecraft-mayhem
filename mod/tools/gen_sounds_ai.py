"""스킬 효과음 AI 후보 생성기 (Stable Audio Open 1.0, diffusers). 로컬 GPU에서 실행, 비용 없음.

- 후보는 build/sfx_candidates/<이름>/c<n>.ogg (빌드 폴더, 커밋 안 함)에 저장한다.
- 고른 후보는 --pick <이름>=<n> 으로 src/main/resources/assets/mayhem/sounds/ai/<이름>.ogg 에 복사한 뒤,
  sounds.json 해당 항목을 "mayhem:ai/<이름>" 으로 손으로 바꾼다. 비교 페이지만 다시 만들기: --page
- 게임 위치 소리이므로 모노로 바꾸고, 앞뒤 무음을 자르고, 끝을 페이드아웃한다.
- 실행: <venv>/python tools/gen_sounds_ai.py [--only skill/dash] [--count 4]   (HuggingFace 로그인·모델 라이선스 동의 필요)
"""
import argparse
import base64
import os
import shutil

import numpy as np
import soundfile as sf

HERE = os.path.dirname(os.path.abspath(__file__))
CANDIDATES = os.path.join(HERE, "..", "build", "sfx_candidates")
AI_OUT = os.path.join(HERE, "..", "src", "main", "resources", "assets", "mayhem", "sounds", "ai")

COMMON = "game sound effect, single shot, clean, punchy, high quality, no music, no voice"
NEGATIVE = "music, melody, speech, vocals, singing, low quality, distorted, noise floor, hiss, reverb tail too long"

# 이름: (프롬프트, 길이 초)
PROMPTS = {
    "skill/dash": ("fast whoosh of a quick dash, air swoosh passing by, short wind burst, " + COMMON, 2.5),
    "skill/shockwave": ("heavy ground slam impact, deep boom with rumbling shockwave and rock debris, cinematic, " + COMMON, 2.5),
    "skill/berserk": ("berserker rage power up, deep monstrous growl with fiery energy surge, aggressive, " + COMMON, 2.2),
    "skill/lifesteal": ("dark magic life drain, short eerie liquid suck with heartbeat thump, vampire, " + COMMON, 2.5),
    "skill/second_wind": ("healing magic revival, rising shimmering chime with deep breath, holy restoration, " + COMMON, 2.2),
    # 회전 베기 적중음은 spin_hit_b c4를 채택(sounds/ai/skill/spin_hit.ogg). 나머지 중 보관할 것은 design/sfx_library
    "skill/spin_hit": ("sharp sword slash cutting through target, quick blade slice impact with crisp metallic edge, slicing hit, " + COMMON, 1.0),
    "skill/spin_hit_b": ("fast katana cut, swift blade swish ending in a crisp clean slice, short cutting sound, " + COMMON, 1.0),
    # 고전 MMO 근접 무기 적중 느낌: 짧고 묵직한 타격 + 살 베이는 소리 + 짧은 쇳소리, 울림 없음
    "skill/spin_hit_c": ("fantasy RPG melee sword hit on enemy, punchy meaty thwack with short blade slice and quick metal clang, retro MMORPG combat hit, dry, no reverb, " + COMMON, 0.8),
    "skill/spin_hit_d": ("heavy one-handed sword strike landing on flesh and armor, crunchy chop impact with tight metallic ring, classic fantasy game melee hit, dry, " + COMMON, 0.8),
    # 아수라장 치명타(2026-12-12): 날카로운 금속성 칭 + 짧은 베기 + 낮은 쿵, 잔향 없이 짧게(연속 치명타에서 뭉개지지 않게)
    # 채택: crit c3 → sounds/ai/skill/crit.ogg, crit_b c3 → sounds/ai/skill/crit_b.ogg (skill.crit에서 무작위)
    "skill/crit": ("critical hit, sharp bright metallic ting with quick blade slash and short deep punchy thud, fighting game critical strike, dry, no reverb, " + COMMON, 0.6),
    "skill/crit_b": ("powerful critical sword strike, crisp shing of steel cutting with heavy bass impact, anime action game crit hit, tight and short, " + COMMON, 0.6),
    "skill/crit_c": ("RPG critical damage hit, punchy impact with sparkling high metallic ring and crunchy slice, satisfying combat feedback, dry, " + COMMON, 0.6),
    "skill/crit_d": ("brutal critical blow, fast slicing swish ending in a hard metallic clang and low boom, arcade combat crit, short, no reverb, " + COMMON, 0.6),
    # 2026-12-13 새 스킬: 바닐라에 맞는 소리가 없는 세 가지
    "skill/meteor": ("huge flaming meteor falling from the sky, rising roaring fire whoosh ending in a massive explosive impact boom, fantasy spell, " + COMMON, 2.5),
    "skill/meteor_b": ("fireball spell crashing down, descending burning whistle then heavy fiery explosion with crackling embers, epic magic, " + COMMON, 2.5),
    "skill/blizzard": ("magical blizzard storm, howling icy wind gust with crackling frost and swirling snow, ice spell, " + COMMON, 3.0),
    "skill/blizzard_b": ("winter storm spell cast, cold whooshing wind vortex with sharp ice crystal shimmer, frosty, " + COMMON, 3.0),
    "skill/rewind": ("time rewind magic, reversed whoosh with ticking clock and warping shimmer sucking backwards, sci-fi fantasy, " + COMMON, 2.0),
    "skill/rewind_b": ("rewinding time spell, tape rewind warble with ethereal reverse chime and clock tick, " + COMMON, 2.0),
    # 2026-12-13 산데비스탄(사이버펑크 2077 산데비스탄 느낌: 깊은 저음 쿵 + 디지털 스윕 + 시간이 늘어지는 울림), 중력장(블랙홀)
    "skill/sandevistan": ("cyberpunk sandevistan implant activation, deep sub bass whoomp followed by a rising digital synth sweep and electric glitch shimmer, time slowing down into slow motion, sci-fi, " + COMMON, 2.5),
    "skill/sandevistan_b": ("sci-fi time dilation activation, heavy bass drop with warped slow-motion whoosh and crackling neon electricity, cyberware speed boost, " + COMMON, 2.5),
    "skill/sandevistan_c": ("futuristic chrome implant overclock, sharp digital zap into deep pitched-down rumble and stretched heartbeat thump, bullet time start, " + COMMON, 2.5),
    "skill/sandevistan_end": ("time snapping back to normal speed, reversed sci-fi whoosh ending with a sharp digital click and quick bass pop, cyberware deactivation, " + COMMON, 1.5),
    "skill/gravity_well": ("black hole forming, deep cosmic sub bass swell with warping space distortion and eerie sci-fi hum, gravity spell cast, " + COMMON, 3.0),
    "skill/gravity_well_b": ("singularity opening, low rumbling vortex with otherworldly reverse swell and dark energy shimmer, space magic, " + COMMON, 3.0),
    "skill/gravity_pull": ("gravitational vortex pulling everything inward, deep rushing wind sucked into a void with low rumble, " + COMMON, 2.5),
    "skill/gravity_hit": ("object crushed into a black hole, heavy deep implosion thud with warped metallic crunch, short, " + COMMON, 1.0),    "skill/frenzy": ("quick electric power up, energetic rising zap with crackle, speed boost, " + COMMON, 1.2),
    "ui/cooldown_ready": ("short bright magical ding, crystal bell ping, ability ready notification, UI, " + COMMON, 0.8),
    "ui/skill_denied": ("short dull error buzz, muted low thud, action denied, UI interface, " + COMMON, 0.6),
    # 기존 UI(현재 바닐라 소리 재사용) 교체 후보
    "ui/reveal_iron": ("card reveal, soft metallic shimmer with light chime, common item appears, UI, " + COMMON, 1.2),
    "ui/reveal_gold": ("card reveal, bright golden sparkle with warm rising chime, rare item appears, UI, " + COMMON, 1.5),
    "ui/reveal_diamond": ("card reveal, brilliant crystalline glitter burst with shining bell chord, epic item appears, UI, " + COMMON, 1.8),
    "ui/reveal_netherite": ("card reveal, dark ominous power surge with deep heavy boom and fiery shimmer, legendary item appears, UI, " + COMMON, 2.2),
    "ui/pick": ("selecting a magic card, satisfying confirm sound with power absorb whoosh, UI, " + COMMON, 1.2),
    "ui/reroll": ("shuffling magic cards, quick card flip swish, UI, " + COMMON, 0.8),
    "ui/forfeit": ("cards dissolving into crystal shards, soft shatter with descending chime, UI, " + COMMON, 1.0),
    "ui/buy": ("shop purchase, crystal coins clink with confirm chime, UI, " + COMMON, 0.8),
    "ui/token_gained": ("level up reward, uplifting magical rising arpeggio chime, UI notification, " + COMMON, 1.5),
    "ui/fragment_gained": ("small crystal shard pickup, tiny bright tinkle, UI, " + COMMON, 0.6),
}


def clean(audio, sr):
    mono = audio.mean(axis=0) if audio.ndim == 2 else audio
    mono = mono - mono.mean()
    # 20ms RMS 포락선 기준으로 -40dB 아래를 무음으로 본다(순간 피크만 남기고 꼬리가 잘리지 않게)
    win = max(1, int(sr * 0.02))
    level = np.sqrt(np.convolve(mono ** 2, np.ones(win) / win, mode="same"))
    loud = np.where(level > level.max() * 0.01)[0]
    if len(loud):
        start = max(0, loud[0] - int(sr * 0.005))
        end = min(len(mono), loud[-1] + int(sr * 0.05))
        mono = mono[start:end]
    fade = min(len(mono) // 4, int(sr * 0.08))
    if fade > 0:
        mono[-fade:] *= np.linspace(1, 0, fade)
    peak = np.abs(mono).max()
    return mono / peak * 0.89 if peak > 0 else mono


def generate(only, count, steps):
    import torch
    from diffusers import StableAudioPipeline

    pipe = StableAudioPipeline.from_pretrained("stabilityai/stable-audio-open-1.0", torch_dtype=torch.float16).to("cuda")
    sr = pipe.vae.sampling_rate
    for name, (prompt, seconds) in PROMPTS.items():
        if only and name not in only.split(","):
            continue
        folder = os.path.join(CANDIDATES, name)
        os.makedirs(folder, exist_ok=True)
        for i in range(count):
            gen = torch.Generator("cuda").manual_seed(1000 + i)
            audio = pipe(prompt, negative_prompt=NEGATIVE, num_inference_steps=steps, audio_end_in_s=seconds,
                         num_waveforms_per_prompt=1, generator=gen).audios[0]
            mono = clean(audio.float().cpu().numpy(), sr)
            sf.write(os.path.join(folder, f"c{i + 1}.ogg"), mono.astype(np.float32), sr, format="OGG", subtype="VORBIS")
            print("wrote", name, i + 1, flush=True)
    page(only)


LABELS = {
    "skill/dash": "돌진", "skill/shockwave": "충격파", "skill/berserk": "광폭화", "skill/lifesteal": "흡혈 일격",
    "skill/second_wind": "기사회생", "skill/spin_hit": "회전 베기 적중 A(칼날 절삭)", "skill/spin_hit_b": "회전 베기 적중 B(빠른 베기)", "skill/spin_hit_c": "회전 베기 적중 C(MMO 근접 타격)", "skill/spin_hit_d": "회전 베기 적중 D(MMO 묵직한 베기)", "skill/frenzy": "연쇄 처치", "skill/sandevistan": "산데비스탄 A", "skill/sandevistan_b": "산데비스탄 B", "skill/sandevistan_c": "산데비스탄 C", "skill/sandevistan_end": "산데비스탄 종료", "skill/gravity_well": "중력장 시전 A", "skill/gravity_well_b": "중력장 시전 B", "skill/gravity_pull": "중력장 끌어당김", "skill/gravity_hit": "블랙홀 충돌", "skill/crit": "치명타 A(칭+베기+쿵)", "skill/crit_b": "치명타 B(강철 베기+저음)", "skill/crit_c": "치명타 C(RPG 반짝 타격)", "skill/crit_d": "치명타 D(베기 끝 금속 충돌)", "ui/cooldown_ready": "스킬 준비 완료",
    "ui/skill_denied": "스킬 대기 중(거절)", "ui/reveal_iron": "증강 등장 - 철", "ui/reveal_gold": "증강 등장 - 금",
    "ui/reveal_diamond": "증강 등장 - 다이아", "ui/reveal_netherite": "증강 등장 - 네더라이트", "ui/pick": "증강 선택",
    "ui/reroll": "리롤", "ui/forfeit": "내려놓기(포기)", "ui/buy": "상점 구매", "ui/token_gained": "선택권 획득",
    "ui/fragment_gained": "조각 획득",
}


def page(only=None):
    """비교 페이지. 소리를 data URI로 넣어 어디서 열어도(파일 미리보기 포함) 재생되게 한다."""
    def audio(path, label):
        if not os.path.exists(path):
            return f"<td class=wait>{label}<br>생성 대기</td>"
        data = base64.b64encode(open(path, "rb").read()).decode()
        return f'<td><audio controls src="data:audio/ogg;base64,{data}"></audio><br>{label}</td>'

    synth = os.path.join(HERE, "..", "build", "sfx_synth")
    rows = []
    for name in PROMPTS:
        if only and name not in only.split(","):
            continue
        cells = f"<td><b>{LABELS.get(name, name)}</b><br><code>{name}</code></td>"
        current = os.path.join(synth, name + ".ogg")
        cells += audio(current, "합성") if os.path.exists(current) else "<td class=wait>합성 없음</td>"
        for i in range(1, 5):
            cells += audio(os.path.join(CANDIDATES, name, f"c{i}.ogg"), f"후보 {i}")
        rows.append(f"<tr>{cells}</tr>")
    html = f"""<!DOCTYPE html><html lang="ko"><meta charset="utf-8"><title>효과음 후보 비교</title>
<style>body{{font-family:sans-serif;background:#141820;color:#e8ecf2;padding:16px}}table{{border-collapse:collapse}}
td{{padding:8px;border-bottom:1px solid #333;text-align:center;font-size:13px}}td:first-child{{text-align:left}}
.wait{{opacity:.5}}audio{{width:180px}}code{{color:#8aa}}</style>
<h2>효과음 후보 비교</h2><p>소리마다 마음에 드는 후보 번호를 알려주세요 (예: 돌진 2, 충격파 4). 현재 소리를 유지해도 됩니다.</p>
<table>{''.join(rows)}</table></html>"""
    os.makedirs(CANDIDATES, exist_ok=True)
    with open(os.path.join(CANDIDATES, "index.html"), "w", encoding="utf-8") as f:
        f.write(html)
    print("page", os.path.join(CANDIDATES, "index.html"))


def pick(choices):
    for choice in choices:
        name, n = choice.split("=")
        src = os.path.join(CANDIDATES, name, f"c{n}.ogg")
        dst = os.path.join(AI_OUT, name + ".ogg")
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        shutil.copyfile(src, dst)
        print("picked", name, "->", dst)


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--only", help="쉼표로 여러 이름")
    ap.add_argument("--count", type=int, default=4)
    ap.add_argument("--steps", type=int, default=100)
    ap.add_argument("--pick", nargs="*")
    ap.add_argument("--page", action="store_true", help="비교 페이지만 다시 만든다")
    args = ap.parse_args()
    if args.page:
        page(args.only)
    elif args.pick:
        pick(args.pick)
    else:
        generate(args.only, args.count, args.steps)
