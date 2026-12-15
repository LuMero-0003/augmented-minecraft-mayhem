package com.mayhem.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Mayhem 스타일 체크박스: 네모 칸 + 글자. 누르면 onPress만 부르고, 체크 상태는 화면이 {@link #checked}로 정한다. */
public class MayhemCheckbox extends MayhemButton {
	private static final int BOX = 9;
	private static final int GAP = 4;
	private final int color;
	private boolean checked;

	public MayhemCheckbox(int x, int y, int height, Component message, int color, OnPress onPress) {
		super(x, y, widthOf(message), height, message, onPress);
		this.color = color;
	}

	public static int widthOf(Component message) {
		return BOX + GAP + Minecraft.getInstance().font.width(message) + 2;
	}

	public MayhemCheckbox checked(boolean checked) {
		this.checked = checked;
		return this;
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor g) {
		Font font = Minecraft.getInstance().font;
		boolean hot = isHovered() || isFocused();
		int x = getX();
		int y = getY() + (getHeight() - BOX) / 2;
		g.fill(x, y, x + BOX, y + BOX, hot ? MayhemUi.TEXT : MayhemUi.TEXT_MUTED);
		g.fill(x + 1, y + 1, x + BOX - 1, y + BOX - 1, 0xFF0A0C10);
		if (checked) {
			g.fill(x + 2, y + 2, x + BOX - 2, y + BOX - 2, color);
		}
		g.text(font, getMessage(), x + BOX + GAP, getY() + (getHeight() - 8) / 2, checked || hot ? color : MayhemUi.TEXT_DIM);
	}
}
