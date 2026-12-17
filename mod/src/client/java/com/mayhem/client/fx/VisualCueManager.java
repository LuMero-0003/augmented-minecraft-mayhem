package com.mayhem.client.fx;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentTier;
import com.mayhem.client.ClientSettings;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;

/**
 * 클라이언트 후처리 연출 관리. 활성 효과는 LocalPlayer.getActivePostEffects()에 덧붙여진다(믹스인).
 * 서버가 보낸 바닐라 /posteffect 목록은 건드리지 않는다.
 *
 * <p>26.4 post_effect 유니폼은 고정값이라, 진행도·세기별 키프레임 JSON을 tick마다 바꿔 끼워 애니메이션한다
 * (tools/gen_post_effects.py). 여러 연출이 겹치면 우선순위가 가장 높은 하나만 보이고, 나머지는 시간은 흐르되 가려진다.
 */
public final class VisualCueManager {
	/** tools/gen_post_effects.py 의 FRAMES와 같아야 한다. 1 tick에 1프레임. */
	public static final int REVEAL_FRAMES = 16;

	/** 우선순위: 충격(단발) > 증강 등장 > 버프(지속) > 상태 — CLAUDE.md §4.2 */
	enum Priority {
		STATUS, BUFF, REVEAL, IMPACT
	}

	/**
	 * @param frames    키프레임 수(생성기와 같아야 함)
	 * @param intensity true면 세기 곡선(서서히 켜졌다 꺼짐), false면 진행도(0→1 한 번)
	 */
	record CueSpec(String path, int frames, boolean intensity, Priority priority) {
	}

	private static final String WATER_PRISON = "water_prison";

	private static final Map<String, CueSpec> CUES = Map.ofEntries(
			Map.entry("dash", new CueSpec("skill/dash", 8, false, Priority.IMPACT)),
			Map.entry("shockwave", new CueSpec("skill/shockwave", 14, false, Priority.IMPACT)),
			Map.entry("crit", new CueSpec("skill/crit", 6, false, Priority.IMPACT)),
			Map.entry("thorns", new CueSpec("skill/thorns", 8, false, Priority.IMPACT)),
			Map.entry("lightning", new CueSpec("skill/lightning", 8, false, Priority.IMPACT)),
			Map.entry("teleport", new CueSpec("skill/teleport", 8, false, Priority.IMPACT)),
			Map.entry("shadow_step", new CueSpec("skill/shadow_step", 10, false, Priority.IMPACT)),
			Map.entry("breath", new CueSpec("skill/breath", 8, true, Priority.BUFF)),
			Map.entry("rage", new CueSpec("skill/rage", 8, true, Priority.BUFF)),
			Map.entry("frenzy", new CueSpec("skill/frenzy", 8, true, Priority.BUFF)),
			Map.entry("lifesteal", new CueSpec("skill/lifesteal", 8, true, Priority.BUFF)),
			Map.entry("second_wind", new CueSpec("skill/second_wind", 8, true, Priority.BUFF)),
			Map.entry("sandevistan", new CueSpec("skill/sandevistan", 8, true, Priority.BUFF)),
			Map.entry("sandevistan_start", new CueSpec("skill/sandevistan_start", 10, false, Priority.IMPACT)),
			Map.entry("sandevistan_end", new CueSpec("skill/sandevistan_end", 10, false, Priority.IMPACT)),
			Map.entry(WATER_PRISON, new CueSpec("skill/water_prison", 8, true, Priority.BUFF)),
			Map.entry("ink", new CueSpec("skill/ink", 16, false, Priority.IMPACT)));

	private static final class Running {
		final String base;
		final CueSpec spec;
		int duration;
		int age;

		Running(String base, CueSpec spec, int duration) {
			this.base = base;
			this.spec = spec;
			this.duration = Math.max(1, duration);
		}

		Identifier frameId() {
			int frame;
			if (spec.intensity()) {
				// 6 tick 동안 켜지고, 끝나기 전 10 tick 동안 꺼진다
				float level = Math.min(Math.min(1F, (age + 1) / 6F), Math.max(0F, (duration - age) / 10F));
				frame = Math.clamp(Math.round(level * spec.frames()) - 1, 0, spec.frames() - 1);
			} else {
				frame = Math.clamp(age * spec.frames() / duration, 0, spec.frames() - 1);
			}
			return Mayhem.id(base + frame);
		}
	}

	private static final List<Running> RUNNING = new ArrayList<>();

	private VisualCueManager() {
	}

	private static ClientSettings.PostEffectLevel level() {
		return ClientSettings.get().postEffectLevel;
	}

	/** 증강 등급 등장 연출. 설정이 OFF면 아무것도 하지 않는다. */
	public static void playAugmentReveal(AugmentTier tier) {
		RUNNING.removeIf(r -> r.spec.priority() == Priority.REVEAL);
		if (level() == ClientSettings.PostEffectLevel.OFF) {
			return;
		}
		CueSpec spec = new CueSpec("augment_reveal/" + tier.getSerializedName(), REVEAL_FRAMES, false, Priority.REVEAL);
		RUNNING.add(new Running(spec.path() + "_" + level().suffix() + "_f", spec, REVEAL_FRAMES));
	}

	/** 서버가 보낸 스킬 연출(VisualCuePayload). 같은 연출이 다시 오면 처음부터. */
	public static void play(String cue, int ticks) {
		CueSpec spec = CUES.get(cue);
		if (spec == null) {
			Mayhem.LOGGER.warn("Unknown visual cue '{}'", cue);
			return;
		}
		RUNNING.removeIf(r -> r.spec == spec);
		if (level() == ClientSettings.PostEffectLevel.OFF) {
			return;
		}
		RUNNING.add(new Running(spec.path() + "_" + level().suffix() + "_f", spec, ticks));
	}

	/** 상태 효과처럼 남은 시간이 바뀌는 연출: 켜져 있으면 처음부터 다시 켜지 않고 끝나는 시각만 맞춘다. */
	private static void hold(String cue, int remaining) {
		CueSpec spec = CUES.get(cue);
		for (Running r : RUNNING) {
			if (r.spec == spec) {
				r.duration = remaining > 0 ? r.age + remaining : Math.min(r.duration, r.age + 10);
				return;
			}
		}
		if (remaining > 0) {
			play(cue, remaining);
		}
	}

	private static void holdWaterPrison() {
		var player = net.minecraft.client.Minecraft.getInstance().player;
		var effect = player == null ? null : player.getEffect(com.mayhem.combat.WaterPrison.EFFECT);
		hold(WATER_PRISON, effect == null ? 0 : effect.isInfiniteDuration() ? 200 : effect.getDuration());
	}

	public static void stop() {
		RUNNING.clear();
	}

	public static void tick() {
		holdWaterPrison();
		RUNNING.removeIf(r -> ++r.age >= r.duration);
	}

	public static List<Identifier> activeEffects() {
		return RUNNING.stream().max(Comparator.comparing((Running r) -> r.spec.priority()).thenComparing(r -> -r.age))
				.map(r -> List.of(r.frameId())).orElse(List.of());
	}
}
