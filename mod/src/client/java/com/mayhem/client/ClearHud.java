package com.mayhem.client;

import com.mayhem.game.GamePhase;
import com.mayhem.network.ClearProgressPayload;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import com.mayhem.client.ui.MayhemUi;

/** 화면 오른쪽 중간(바닐라 사이드바 위치, 토스트와 겹치지 않게) 클리어 목표 목록. 서버가 보낸 진행도를 표시만 한다. */
public final class ClearHud implements HudElement {
	private static ClearProgressPayload state;

	public static void apply(ClearProgressPayload payload) {
		state = payload;
	}

	public static ClearProgressPayload state() {
		return state;
	}

	public static void reset() {
		state = null;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		Minecraft minecraft = Minecraft.getInstance();
		if (AugmentHud.hiddenByScreen(minecraft) || BattleRoyaleHud.state().active() || StartEffectOverlay.playing()) {
			return;
		}
		Font font = minecraft.font;
		// 보여줄 목표가 없어도 패널은 항상 띄우고 상태 문구를 보여준다
		if (state == null || state.phase() == GamePhase.LOBBY || state.entries().isEmpty()) {
			drawStatus(graphics, font, Component.translatable(state == null || state.phase() == GamePhase.LOBBY
					? "mayhem.clear.hud.lobby" : "mayhem.clear.hud.no_goals"));
			return;
		}
		boolean ended = state.phase() == GamePhase.ENDED;
		Component header = ended ? Component.translatable("mayhem.clear.hud.ended")
				: Component.translatable("mayhem.clear.hud.title", Component.translatable(state.mode().translationKey()));
		int width = 20 + font.width(header);
		for (ClearProgressPayload.Entry entry : state.entries()) {
			width = Math.max(width, 23 + font.width(entry.label()) + countWidth(font, entry));
		}
		width = Math.min(width, graphics.guiWidth() / 3);
		// 이름이 칸보다 길면 자르지 않고 여러 줄로 넘긴다(개수 칸 폭은 가장 긴 "목표/목표" 기준)
		java.util.List<java.util.List<net.minecraft.util.FormattedCharSequence>> labels = new java.util.ArrayList<>();
		int height = 18 + 2;
		for (ClearProgressPayload.Entry entry : state.entries()) {
			var lines = font.split(entry.label(), Math.max(20, width - 23 - countWidth(font, entry)));
			labels.add(lines);
			height += rowHeight(lines.size());
		}
		int x = graphics.guiWidth() - width - 4;
		int y = Math.max(40, graphics.guiHeight() / 2 - height / 2 - 20);
		int accent = ended ? MayhemUi.SUCCESS : MayhemUi.GOLD;
		MayhemUi.accentPanel(graphics, x, y, width, height, accent);
		MayhemUi.icon(graphics, MayhemUi.ICON_GOAL, x + 5, y + 3, 12);
		graphics.text(font, header, x + 20, y + 5, accent);
		graphics.fill(x + 4, y + 16, x + width - 4, y + 17, 0x30FFFFFF);
		int rowY = y + 19;
		for (int index = 0; index < state.entries().size(); index++) {
			ClearProgressPayload.Entry entry = state.entries().get(index);
			var lines = labels.get(index);
			boolean done = entry.progress() >= entry.goal();
			// 체크 상자
			graphics.fill(x + 6, rowY + 1, x + 13, rowY + 8, done ? MayhemUi.SUCCESS : MayhemUi.PANEL_INSET);
			MayhemUi.bevel(graphics, x + 6, rowY + 1, 7, 7, 0x60FFFFFF, 0x90000000);
			int textRight = x + width - 6;
			if (entry.goal() > 1) {
				String count = entry.progress() + "/" + entry.goal();
				graphics.text(font, count, textRight - font.width(count), rowY, done ? MayhemUi.SUCCESS : MayhemUi.TEXT_DIM);
			}
			for (int line = 0; line < lines.size(); line++) {
				graphics.text(font, lines.get(line), x + 17, rowY + line * LINE_HEIGHT, done ? MayhemUi.TEXT_MUTED : MayhemUi.TEXT);
			}
			int barY = rowY + (lines.size() - 1) * LINE_HEIGHT + 9;
			if (entry.goal() > 1 && !done) {
				MayhemUi.bar(graphics, x + 17, barY, width - 23, 2, (float) entry.progress() / entry.goal(),
						MayhemUi.GOLD);
			}
			rowY += rowHeight(lines.size());
		}
	}

	private static final int LINE_HEIGHT = 10;

	private static int rowHeight(int lines) {
		return 13 + (Math.max(1, lines) - 1) * LINE_HEIGHT;
	}

	/** 개수 칸 폭(가장 긴 "목표/목표" + 간격). 목표가 1이면 칸 없음 */
	private static int countWidth(Font font, ClearProgressPayload.Entry entry) {
		return entry.goal() > 1 ? font.width(entry.goal() + "/" + entry.goal()) + 4 : 0;
	}

	private static void drawStatus(GuiGraphicsExtractor graphics, Font font, Component status) {
		Component header = Component.translatable("mayhem.clear.hud.header");
		int width = Math.min(Math.max(20 + font.width(header), 12 + font.width(status)) + 10, graphics.guiWidth() / 3);
		var lines = font.split(status, width - 12);
		int height = 22 + lines.size() * LINE_HEIGHT;
		int x = graphics.guiWidth() - width - 4;
		int y = Math.max(40, graphics.guiHeight() / 2 - height / 2 - 20);
		MayhemUi.accentPanel(graphics, x, y, width, height, MayhemUi.TEXT_MUTED);
		MayhemUi.icon(graphics, MayhemUi.ICON_GOAL, x + 5, y + 3, 12);
		graphics.text(font, header, x + 20, y + 5, MayhemUi.TEXT_DIM);
		graphics.fill(x + 4, y + 16, x + width - 4, y + 17, 0x30FFFFFF);
		for (int line = 0; line < lines.size(); line++) {
			graphics.text(font, lines.get(line), x + 6, y + 20 + line * LINE_HEIGHT, MayhemUi.TEXT_MUTED);
		}
	}
}
