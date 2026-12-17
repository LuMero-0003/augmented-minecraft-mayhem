"""증강 등장 연출 키프레임 post_effect JSON 생성기.

26.4 post_effect 유니폼은 JSON 고정값이라 런타임에 바꿀 수 없다. 그래서 진행도(Progress)마다 JSON을 하나씩 만들고
클라이언트(VisualCueManager)가 tick마다 다음 프레임 id로 바꿔 끼운다.
    mayhem:augment_reveal/<tier>_<level>_f<frame>
실행: python tools/gen_post_effects.py  (mod 폴더 기준, 결과는 리소스에 커밋)
"""
import json
import os
import shutil

# 스킬 연출(클라이언트 VisualCueManager의 CueSpec과 이름·프레임 수가 같아야 한다)
# 모드 progress: 프레임 i의 Progress = i/(n-1) / intensity: 프레임 i(1..n)의 Intensity = i/n
SKILL_CUES = {
    "rage": dict(shader="skill_vignette", block="SkillVignetteConfig", tint=[1.0, 0.12, 0.08], frames=8, mode="intensity", pulse=1.6),
    "frenzy": dict(shader="skill_vignette", block="SkillVignetteConfig", tint=[1.0, 0.78, 0.15], frames=8, mode="intensity", pulse=2.4),
    "lifesteal": dict(shader="skill_vignette", block="SkillVignetteConfig", tint=[0.75, 0.0, 0.12], frames=8, mode="intensity", pulse=3.0),
    "second_wind": dict(shader="skill_vignette", block="SkillVignetteConfig", tint=[0.3, 1.0, 0.45], frames=8, mode="intensity", pulse=1.0),
    "dash": dict(shader="speed_lines", block="SpeedLinesConfig", tint=[0.85, 0.95, 1.0], frames=8, mode="progress"),
    "shockwave": dict(shader="shockwave_ripple", block="ShockwaveConfig", tint=[0.55, 0.45, 0.35], frames=14, mode="progress"),
    # 2026-12-13: 치명타·가시·낙뢰(방사형 타격), 회전 베기(회전 궤적), 브레스(열기 일렁임)
    "crit": dict(shader="impact_burst", block="ImpactBurstConfig", tint=[1.0, 0.22, 0.16], frames=6, mode="progress", extra={"Spikes": 10.0}),
    "thorns": dict(shader="impact_burst", block="ImpactBurstConfig", tint=[0.55, 0.85, 0.3], frames=8, mode="progress", extra={"Spikes": 16.0}),
    "lightning": dict(shader="impact_burst", block="ImpactBurstConfig", tint=[0.55, 0.78, 1.0], frames=8, mode="progress", extra={"Spikes": 6.0}),
    "breath": dict(shader="heat_haze", block="HeatHazeConfig", tint=[0.72, 0.28, 1.0], frames=8, mode="intensity", pulse=1.0),
    # 2026-12-12: 순간이동(가운데로 빨려 드는 흐림·보랏빛), 그림자 밟기(연기 어둠·색 빠짐)
    "teleport": dict(shader="warp_tunnel", block="WarpTunnelConfig", tint=[0.62, 0.3, 1.0], frames=8, mode="progress"),
    "shadow_step": dict(shader="shadow_veil", block="ShadowVeilConfig", tint=[0.22, 0.12, 0.3], frames=10, mode="progress"),
    # 2026-12-13 산데비스탄(사이버펑크 2077 연출 참고): 연한 청록 물들임 + 가속 흐림·색수차·속도선, 시작·종료 순간 물결
    "sandevistan": dict(shader="sandevistan", block="SandevistanConfig", tint=[0.55, 1.0, 0.92], frames=8, mode="intensity", pulse=1.0),
    "sandevistan_start": dict(shader="sandevistan_burst", block="SandevistanBurstConfig", tint=[0.55, 1.0, 0.92], frames=10, mode="progress", extra={"Fade": 0.0}),
    "sandevistan_end": dict(shader="sandevistan_burst", block="SandevistanBurstConfig", tint=[0.55, 1.0, 0.92], frames=10, mode="progress", extra={"Fade": 1.0}),
    # 2026-12-14 먹물 주머니: 화면에 먹물 얼룩이 붙었다 흘러내림(실명 대신)
    # 2026-12-17 물 감옥: 물에 들어간 것처럼 반투명한 물빛 막과 일렁임
    "water_prison": dict(shader="water_veil", block="WaterVeilConfig", tint=[0.16, 0.45, 0.85], frames=8, mode="intensity", pulse=1.0),
    "ink": dict(shader="ink_splat", block="InkSplatConfig", tint=[0.03, 0.02, 0.06], frames=16, mode="progress"),
}

FRAMES = 16  # VisualCueManager.REVEAL_FRAMES 와 같아야 한다
TIERS = {
    "iron": [0.85, 0.88, 0.92],
    "gold": [1.0, 0.78, 0.24],
    "diamond": [0.30, 0.92, 0.90],
    "netherite": [0.78, 0.49, 1.0],
    "emerald": [0.24, 0.86, 0.52],
}
LEVELS = {"low": 0.35, "medium": 0.7, "high": 1.0}

root = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "mayhem", "post_effect")
out = os.path.join(root, "augment_reveal")
shutil.rmtree(out, ignore_errors=True)
os.makedirs(out)

for tier, tint in TIERS.items():
    for level, strength in LEVELS.items():
        for frame in range(FRAMES):
            progress = frame / (FRAMES - 1)
            chain = {
                "targets": {"swap": {}},
                "passes": [
                    {
                        "vertex_shader": "minecraft:core/screentriangle",
                        "fragment_shader": "mayhem:post/augment_reveal",
                        "inputs": [{"sampler_name": "In", "target": "minecraft:main"}],
                        "output": "swap",
                        "uniforms": {
                            "AugmentRevealConfig": [
                                {"name": "TintColor", "type": "vec3", "value": tint},
                                {"name": "Strength", "type": "float", "value": strength},
                                {"name": "Progress", "type": "float", "value": round(progress, 4)},
                            ]
                        },
                    },
                    {
                        "vertex_shader": "minecraft:core/screentriangle",
                        "fragment_shader": "minecraft:post/blit",
                        "inputs": [{"sampler_name": "In", "target": "swap"}],
                        "uniforms": {"BlitConfig": [{"name": "ColorModulate", "type": "vec4", "value": [1.0, 1.0, 1.0, 1.0]}]},
                        "output": "minecraft:main",
                    },
                ],
            }
            with open(os.path.join(out, f"{tier}_{level}_f{frame}.json"), "w", encoding="utf-8") as f:
                json.dump(chain, f, indent=2)
print("generated", len(TIERS) * len(LEVELS) * FRAMES, "reveal files")


def chain(shader, block, uniforms):
    return {
        "targets": {"swap": {}},
        "passes": [
            {
                "vertex_shader": "minecraft:core/screentriangle",
                "fragment_shader": "mayhem:post/" + shader,
                "inputs": [{"sampler_name": "In", "target": "minecraft:main"}],
                "output": "swap",
                "uniforms": {block: uniforms},
            },
            {
                "vertex_shader": "minecraft:core/screentriangle",
                "fragment_shader": "minecraft:post/blit",
                "inputs": [{"sampler_name": "In", "target": "swap"}],
                "uniforms": {"BlitConfig": [{"name": "ColorModulate", "type": "vec4", "value": [1.0, 1.0, 1.0, 1.0]}]},
                "output": "minecraft:main",
            },
        ],
    }


skill_out = os.path.join(root, "skill")
shutil.rmtree(skill_out, ignore_errors=True)
os.makedirs(skill_out)
count = 0
for cue, spec in SKILL_CUES.items():
    for level, strength in LEVELS.items():
        for frame in range(spec["frames"]):
            uniforms = [
                {"name": "TintColor", "type": "vec3", "value": spec["tint"]},
                {"name": "Strength", "type": "float", "value": strength},
            ]
            if spec["mode"] == "intensity":
                uniforms.append({"name": "Intensity", "type": "float", "value": round((frame + 1) / spec["frames"], 4)})
                uniforms.append({"name": "PulseSpeed", "type": "float", "value": spec["pulse"]})
            else:
                uniforms.append({"name": "Progress", "type": "float", "value": round(frame / (spec["frames"] - 1), 4)})
            for name, value in spec.get("extra", {}).items():
                uniforms.append({"name": name, "type": "float", "value": value})
            with open(os.path.join(skill_out, f"{cue}_{level}_f{frame}.json"), "w", encoding="utf-8") as f:
                json.dump(chain(spec["shader"], spec["block"], uniforms), f, indent=2)
            count += 1
print("generated", count, "skill cue files")
