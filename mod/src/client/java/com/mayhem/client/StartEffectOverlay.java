package com.mayhem.client;

import com.mayhem.augment.AugmentTier;
import com.mayhem.client.fx.MayhemSounds;
import com.mayhem.client.fx.VisualCueManager;
import com.mayhem.client.ui.MayhemUi;
import com.mayhem.game.StartEffects;
import com.mayhem.network.StartEffectPayload;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * 시작 효과 슬롯머신 연출(S2C start_effect). 화면 가운데에서 효과 이름이 바뀌며 돌다가 점점 느려지고,
 * 멈추면 확정음·후처리와 함께 큰 이름과 설명을 보여 준 뒤 사라진다. 길이는 서버 StartEffects.SPIN_TICKS/ROLL_TICKS와 같다.
 */
public final class StartEffectOverlay implements HudElement {
	private static final long SPIN_MS = StartEffects.SPIN_TICKS * 50L;
	private static final long TOTAL_MS = StartEffects.ROLL_TICKS * 50L;
	private static final long FADE_MS = 1000;

	private static long startedAt = -1;
	private static List<String> sequence = List.of();
	private static long[] stepTimes = new long[0];
	private static int lastStep = -1;
	private static boolean revealed;
	private static String result = "";

	public static void accept(StartEffectPayload payload) {
		List<String> pool = payload.pool().isEmpty() ? List.of(payload.effect()) : payload.pool();
		List<Long> times = new ArrayList<>();
		double interval = 45;
		for (double t = 0; t < SPIN_MS; t += interval, interval *= 1.09) {
			times.add((long) t);
		}
		int n = times.size();
		int resultIndex = Math.max(0, pool.indexOf(payload.effect()));
		List<String> seq = new ArrayList<>(n);
		for (int k = 0; k < n; k++) {
			seq.add(k == n - 1 ? payload.effect() : pool.get(Math.floorMod(resultIndex - (n - 1 - k), pool.size())));
		}
		sequence = seq;
		stepTimes = times.stream().mapToLong(Long::longValue).toArray();
		result = payload.effect();
		startedAt = MayhemUi.now();
		lastStep = -1;
		revealed = false;
	}

	public static void reset() {
		startedAt = -1;
	}

	private static Component name(String id) {
		return StartEffects.Effect.of(id).map(e -> (Component) Component.translatable(StartEffects.nameKey(e)))
				.orElse(Component.literal(id));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		if (startedAt < 0) {
			return;
		}
		long t = MayhemUi.now() - startedAt;
		if (t >= TOTAL_MS) {
			startedAt = -1;
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		Font font = minecraft.font;
		int cx = graphics.guiWidth() / 2;
		int cy = graphics.guiHeight() / 2 - 20;
		float alpha = t > TOTAL_MS - FADE_MS ? (TOTAL_MS - t) / (float) FADE_MS : 1F;
		if (alpha <= 0.03F) {
			return;
		}
		int bandAlpha = (int) (170 * alpha);
		graphics.fill(0, cy - 34, graphics.guiWidth(), cy + 46, MayhemUi.withAlpha(0xFF000000, bandAlpha));
		graphics.fill(0, cy - 34, graphics.guiWidth(), cy - 33, MayhemUi.withAlpha(MayhemUi.GOLD, (int) (255 * alpha)));
		graphics.fill(0, cy + 45, graphics.guiWidth(), cy + 46, MayhemUi.withAlpha(MayhemUi.GOLD, (int) (255 * alpha)));
		int titleColor = MayhemUi.withAlpha(0xFFBFC3CC, Math.max(8, (int) (255 * alpha)));
		graphics.centeredText(font, Component.translatable("mayhem.start_effect.title"), cx, cy - 28, titleColor);

		if (t < SPIN_MS) {
			int step = 0;
			while (step + 1 < stepTimes.length && stepTimes[step + 1] <= t) {
				step++;
			}
			if (step != lastStep) {
				lastStep = step;
				MayhemSounds.startEffectTick(step / (float) Math.max(1, stepTimes.length - 1));
			}
			drawScaled(graphics, font, name(sequence.get(step)), cx, cy - 2, 2.5F, 0xFFFFFFFF);
			return;
		}
		if (!revealed) {
			revealed = true;
			MayhemSounds.startEffectReveal();
			VisualCueManager.playAugmentReveal(AugmentTier.DIAMOND);
		}
		float pop = MayhemUi.easeOutBack(Math.min(1F, (t - SPIN_MS) / 350F));
		int color = MayhemUi.withAlpha(MayhemUi.GOLD, Math.max(8, (int) (255 * alpha)));
		drawScaled(graphics, font, name(result), cx, cy - 4, 3F * Math.max(0.2F, pop), color);
		StartEffects.Effect.of(result).ifPresent(effect -> {
			int descColor = MayhemUi.withAlpha(0xFFFFFFFF, Math.max(8, (int) (255 * alpha)));
			List<net.minecraft.util.FormattedCharSequence> lines = font.split(
					Component.translatable(StartEffects.descKey(effect)), Math.min(360, graphics.guiWidth() - 40));
			int y = cy + 24;
			for (net.minecraft.util.FormattedCharSequence line : lines) {
				graphics.centeredText(font, line, cx, y, descColor);
				y += 10;
			}
		});
	}

	private static void drawScaled(GuiGraphicsExtractor graphics, Font font, Component text, int cx, int cy, float scale, int color) {
		var pose = graphics.pose();
		pose.pushMatrix();
		pose.translate(cx, cy);
		pose.scale(scale, scale);
		graphics.centeredText(font, text, 0, -4, color);
		pose.popMatrix();
	}
}