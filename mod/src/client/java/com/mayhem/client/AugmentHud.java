package com.mayhem.client;

import com.mayhem.augment.AugmentTier;
import com.mayhem.client.ui.MayhemUi;
import com.mayhem.network.AugmentStatePayload;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * 좌상단 증강 HUD: 레벨 배지 + 경험치 막대, 선택권·조각·리롤권 수, 선택 대기 안내.
 * 항상 표시한다(값이 0이어도). Mayhem 화면이 열려 있을 때만 숨긴다(화면에 같은 정보가 있거나 겹치므로).
 */
public final class AugmentHud implements HudElement {
	private static final int X = 4;
	private static final int Y = 4;
	private static final int WIDTH = 118;

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		Minecraft minecraft = Minecraft.getInstance();
		if (hiddenByScreen(minecraft) || minecraft.player == null) {
			return;
		}
		AugmentStatePayload.XpView xp = ClientAugmentState.xp();
		int tokens = ClientAugmentState.tokens();
		int netherite = ClientAugmentState.netheriteTokens();
		int fragments = ClientAugmentState.fragments();
		int rerolls = ClientAugmentState.rerolls();
		boolean waiting = ClientAugmentState.offer().isPresent();
		Font font = minecraft.font;
		MayhemUi.accentPanel(graphics, X, Y, WIDTH, 34, MayhemUi.XP);
		drawXpBar(graphics, minecraft, xp, X + 5, Y + 4, WIDTH - 10);

		// 보유 자원: 아이콘 + 수
		int cx = X + 5;
		int cy = Y + 18;
		cx = counter(graphics, font, MayhemUi.ICON_TOKEN, tokens, cx, cy, tokens > 0 ? MayhemUi.GOLD : MayhemUi.TEXT_DIM);
		if (netherite > 0) {
			// 네더라이트 선택권은 있을 때만 등급 색으로 표시
			cx = counter(graphics, font, MayhemUi.ICON_TOKEN, netherite, cx, cy, MayhemUi.tierColor(AugmentTier.NETHERITE));
		}
		cx = counter(graphics, font, MayhemUi.ICON_FRAGMENT, fragments, cx, cy, MayhemUi.FRAGMENT);
		counter(graphics, font, MayhemUi.ICON_TICKET, rerolls, cx, cy, MayhemUi.ACCENT);

		if (waiting || tokens + netherite > 0) {
			Component key = AugmentKeys.OPEN.getTranslatedKeyMessage();
			Component text = waiting ? Component.translatable("mayhem.hud.offer_waiting", key)
					: netherite > 0 ? Component.translatable("mayhem.hud.netherite_tokens", netherite, key)
					: Component.translatable("mayhem.hud.tokens", tokens, key);
			int w = font.width(text) + 12;
			int py = Y + 37;
			float glow = MayhemUi.pulse(1400);
			graphics.fill(X, py, X + w, py + 14, MayhemUi.withAlpha(0x2A2108, 0xD0));
			MayhemUi.bevel(graphics, X, py, w, 14, MayhemUi.withAlpha(MayhemUi.GOLD, 0x50 + (int) (glow * 0x90)),
					0x90000000);
			graphics.text(font, text, X + 6, py + 3, MayhemUi.mix(MayhemUi.GOLD, 0xFFFFFFFF, glow * 0.35F));
		}
	}

	/** Mayhem 화면(증강·상점·현황·관리자)이 열려 있으면 HUD를 숨긴다. 바닐라 화면(채팅·인벤토리 등)에서는 계속 보인다. */
	public static boolean hiddenByScreen(Minecraft minecraft) {
		var screen = minecraft.gui.screen();
		return screen != null && screen.getClass().getPackageName().startsWith("com.mayhem");
	}

	private static int counter(GuiGraphicsExtractor graphics, Font font, Identifier icon, int value, int x, int y,
			int color) {
		MayhemUi.icon(graphics, icon, x, y - 4 + 2, 12);
		String text = String.valueOf(value);
		graphics.text(font, text, x + 14, y, color);
		return x + 14 + font.width(text) + 10;
	}

	/** 레벨 배지 + 다음 레벨까지 진행 막대. 보유 현황 화면에서도 쓴다. */
	public static void drawXpBar(GuiGraphicsExtractor graphics, Minecraft minecraft, AugmentStatePayload.XpView xp,
			int x, int y, int width) {
		Font font = minecraft.font;
		String level = String.valueOf(xp.level());
		int badge = Math.max(18, font.width(level) + 8);
		graphics.fill(x, y, x + badge, y + 11, 0xFF20341A);
		MayhemUi.bevel(graphics, x, y, badge, 11, MayhemUi.withAlpha(MayhemUi.XP, 0xA0), 0x90000000);
		graphics.centeredText(font, level, x + badge / 2 + 1, y + 2, MayhemUi.XP);

		int span = Math.max(1, xp.nextLevel() - xp.levelStart());
		float progress = (float) Math.clamp(xp.xp() - xp.levelStart(), 0, span) / span;
		String numbers = Math.clamp(xp.xp() - xp.levelStart(), 0, span) + "/" + span;
		int numbersWidth = font.width(numbers);
		int barX = x + badge + 4;
		MayhemUi.bar(graphics, barX, y + 3, width - badge - 4 - numbersWidth - 4, 5, progress, MayhemUi.XP);
		graphics.text(font, numbers, x + width - numbersWidth, y + 2, MayhemUi.TEXT_DIM);
	}
}
