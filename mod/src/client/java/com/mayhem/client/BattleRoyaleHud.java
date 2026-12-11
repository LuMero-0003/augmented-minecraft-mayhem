package com.mayhem.client;

import com.mayhem.network.BattleRoyaleStatePayload;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import com.mayhem.client.ui.MayhemUi;

/** 배틀로얄 정보(목숨·생존자·자기장 단계·평화 시간). 화면 오른쪽 중간, 서버 계산값을 표시만 한다. */
public final class BattleRoyaleHud implements HudElement {
	private static BattleRoyaleStatePayload state = BattleRoyaleStatePayload.INACTIVE;

	public static void apply(BattleRoyaleStatePayload payload) {
		state = payload;
	}

	public static BattleRoyaleStatePayload state() {
		return state;
	}

	public static void reset() {
		state = BattleRoyaleStatePayload.INACTIVE;
	}

	private static String time(int seconds) {
		return String.format("%d:%02d", seconds / 60, seconds % 60);
	}

	public static List<Component> lines(BattleRoyaleStatePayload s) {
		List<Component> lines = new ArrayList<>();
		lines.add(s.lives() > 0 ? Component.translatable("mayhem.br.hud.lives", s.lives(), s.alive())
				: Component.translatable("mayhem.br.hud.spectating"));
		if (s.ended()) {
			lines.add(Component.translatable("mayhem.clear.hud.ended"));
			return lines;
		}
		if (s.peaceSeconds() > 0) {
			lines.add(Component.translatable("mayhem.br.hud.peace", time(s.peaceSeconds())));
		}
		if (s.stage() > s.phases()) {
			lines.add(Component.translatable("mayhem.br.hud.final"));
		} else {
			lines.add(Component.translatable(s.shrinking() ? "mayhem.br.hud.shrinking" : "mayhem.br.hud.wait", s.stage(),
					s.phases(), time(s.secondsToNext())));
		}
		lines.add(Component.translatable("mayhem.br.hud.border", s.borderSize()));
		return lines;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!state.active() || AugmentHud.hiddenByScreen(minecraft)) {
			return;
		}
		Font font = minecraft.font;
		BattleRoyaleStatePayload s = state;
		boolean peace = !s.ended() && s.peaceSeconds() > 0;
		// 폭: 가장 긴 문구에 맞춘다(최소 120, 화면 1/3 이하)
		int width = 120;
		for (Component text : java.util.List.of(
				Component.translatable(s.shrinking() ? "mayhem.br.hud.shrinking_short" : "mayhem.br.hud.wait_short",
						s.stage(), s.phases()),
				Component.translatable("mayhem.br.hud.border", s.borderSize()),
				Component.translatable("mayhem.br.hud.peace", time(s.peaceSeconds())))) {
			width = Math.max(width, font.width(text) + 12);
		}
		width = Math.max(width, 19 + font.width(Component.translatable("mayhem.br.hud.spectating"))
				+ font.width(Component.translatable("mayhem.br.hud.alive", s.alive())) + 12);
		width = Math.min(width, Math.max(120, graphics.guiWidth() / 3));
		int height = s.ended() ? 36 : 58 + (peace ? 12 : 0);
		int x = graphics.guiWidth() - width - 4;
		int y = Math.max(40, graphics.guiHeight() / 2 - height / 2 - 20);
		int accent = s.shrinking() ? 0xFFFF8A3D : MayhemUi.DANGER;
		MayhemUi.accentPanel(graphics, x, y, width, height, accent);

		// 1행: 목숨 · 생존자
		MayhemUi.icon(graphics, MayhemUi.ICON_LIVES, x + 5, y + 4, 12);
		if (s.lives() > 0) {
			graphics.text(font, "×" + s.lives(), x + 19, y + 6, 0xFFFF8080);
		} else {
			graphics.text(font, Component.translatable("mayhem.br.hud.spectating"), x + 19, y + 6, MayhemUi.TEXT_MUTED);
		}
		Component alive = Component.translatable("mayhem.br.hud.alive", s.alive());
		if (s.lives() > 0) {
			graphics.text(font, alive, x + width - 6 - font.width(alive), y + 6, MayhemUi.TEXT_DIM);
		}
		graphics.fill(x + 4, y + 18, x + width - 4, y + 19, 0x30FFFFFF);
		if (s.ended()) {
			graphics.text(font, Component.translatable("mayhem.clear.hud.ended"), x + 6, y + 23, MayhemUi.GOLD);
			return;
		}
		// 2행: 자기장 단계(점) + 남은 시간
		MayhemUi.icon(graphics, MayhemUi.ICON_ZONE, x + 5, y + 22, 12);
		int dotX = x + 20;
		for (int i = 1; i <= s.phases(); i++) {
			int color = i < s.stage() ? accent : i == s.stage() ? (s.shrinking()
					? MayhemUi.mix(accent, 0xFFFFFFFF, MayhemUi.pulse(700) * 0.5F) : MayhemUi.TEXT) : 0xFF3A404A;
			graphics.fill(dotX, y + 26, dotX + 6, y + 30, color);
			dotX += 8;
		}
		Component phase = s.stage() > s.phases() ? Component.translatable("mayhem.br.hud.final")
				: Component.literal(time(s.secondsToNext()));
		graphics.text(font, phase, x + width - 6 - font.width(phase), y + 24, s.shrinking() ? accent : MayhemUi.TEXT);
		// 3행: 상태 문구 + 자기장 크기
		Component status = s.stage() > s.phases() ? Component.translatable("mayhem.br.hud.border", s.borderSize())
				: Component.translatable(s.shrinking() ? "mayhem.br.hud.shrinking_short" : "mayhem.br.hud.wait_short",
						s.stage(), s.phases());
		graphics.text(font, status, x + 6, y + 37, MayhemUi.TEXT_DIM);
		Component size = Component.translatable("mayhem.br.hud.border", s.borderSize());
		if (s.stage() <= s.phases()) {
			graphics.text(font, size, x + 6, y + 47, MayhemUi.TEXT_MUTED);
		}
		if (peace) {
			graphics.text(font, Component.translatable("mayhem.br.hud.peace", time(s.peaceSeconds())), x + 6, y + 59,
					MayhemUi.SUCCESS);
		}
	}
}
