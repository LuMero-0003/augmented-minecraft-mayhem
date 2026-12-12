package com.mayhem.client.fx;

import com.mayhem.network.DamageNumberPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;

/**
 * 내가 준 피해량 표시(S2C {@code mayhem:damage_number}, 서버가 때린 본인에게만 보냄). 바닐라 tick 기즈모 글자로
 * 대상 머리 위에 숫자를 띄우고 위로 떠오르며 사라진다.
 * <ul>
 * <li>일반: 주황 숫자만.</li>
 * <li>치명타(증강 치명타·바닐라 낙하 치명타): 치명타 연출(후처리 {@code crit})과 같은 붉은 숫자 + 위에 작은 흰 글씨로 최종 배율
 * (둘 다면 곱한 값). 본인에게만 들리는 치명타 효과음.</li>
 * </ul>
 */
public final class DamageNumbers {
	private static final int LIFE = 24;
	private static final int ORANGE = 0xFFFF9A2E;
	private static final int CRIT = 0xFFFF3A28;
	private static final int WHITE = 0xFFFFFFFF;
	private static final float NUMBER_SCALE = 0.4F;
	private static final float CRIT_SCALE = 0.5F;
	private static final float MULTIPLIER_SCALE = 0.22F;

	private record Entry(Vec3 at, String text, float multiplier, boolean crit, double drift) {
	}

	private static final class Live {
		final Entry entry;
		int age;

		Live(Entry entry) {
			this.entry = entry;
		}
	}

	private static final List<Live> LIVE = new ArrayList<>();

	private DamageNumbers() {
	}

	public static void accept(DamageNumberPayload payload) {
		Minecraft minecraft = Minecraft.getInstance();
		float multiplier = payload.critMultiplier() * (payload.vanillaCrit() ? 1.5F : 1F);
		boolean crit = payload.critMultiplier() > 1.0001F || payload.vanillaCrit();
		double drift = (minecraft.level != null ? minecraft.level.getRandom().nextDouble() - 0.5 : 0) * 0.6;
		if (LIVE.size() > 64) {
			LIVE.removeFirst();
		}
		LIVE.add(new Live(new Entry(new Vec3(payload.x(), payload.y() + 0.3, payload.z()), format(payload.amount()),
				multiplier, crit, drift)));
		if (crit) {
			VisualCueManager.play("crit", 6);
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(Holder.direct(SoundEvents.PLAYER_ATTACK_STRONG), 1.35F, 0.6F));
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(Holder.direct(SoundEvents.AMETHYST_BLOCK_CHIME), 1.8F, 0.8F));
		}
	}

	/** 소수점 한 자리(정수면 정수만). */
	static String format(float amount) {
		float rounded = Math.round(amount * 10F) / 10F;
		return rounded == Math.round(rounded) ? Integer.toString(Math.round(rounded))
				: String.format(Locale.ROOT, "%.1f", rounded);
	}

	/** 배율: 소수점 둘째 자리까지, 끝의 0은 뺀다(x1.5, x2.25). */
	static String multiplier(float value) {
		String text = String.format(Locale.ROOT, "%.2f", value);
		return text.replaceAll("0+$", "").replaceAll("\\.$", "");
	}

	public static void reset() {
		LIVE.clear();
	}

	public static void tick(Minecraft minecraft) {
		LIVE.removeIf(live -> ++live.age >= LIFE);
		if (LIVE.isEmpty() || minecraft.level == null) {
			return;
		}
		try (var collection = minecraft.collectPerTickGizmos()) {
			for (Live live : LIVE) {
				Entry e = live.entry;
				float t = live.age / (float) LIFE;
				float alpha = Math.clamp((1F - t) * 2.2F, 0F, 1F);
				// 처음엔 빠르게, 점점 느리게 떠오른다
				Vec3 at = e.at().add(e.drift() * t, 0.9 * (1 - (1 - t) * (1 - t)), 0);
				float pop = e.crit() ? CRIT_SCALE * (1F + 0.35F * Math.max(0F, 1F - live.age / 4F)) : NUMBER_SCALE;
				Gizmos.billboardText(e.text(), at,
						TextGizmo.Style.forColorAndCentered(ARGB.multiplyAlpha(e.crit() ? CRIT : ORANGE, alpha)).withScale(pop))
						.setAlwaysOnTop();
				if (e.crit()) {
					Gizmos.billboardText("x" + multiplier(e.multiplier()), at.add(0, 0.26, 0),
							TextGizmo.Style.forColorAndCentered(ARGB.multiplyAlpha(WHITE, alpha)).withScale(MULTIPLIER_SCALE))
							.setAlwaysOnTop();
				}
			}
		}
	}
}
