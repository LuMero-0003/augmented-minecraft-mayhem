package com.mayhem.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Mayhem 스타일 버튼. 바닐라 Button과 같은 입력·내레이션을 쓰고 그리기만 바꾼다.
 * {@link #builder}는 바닐라 {@code Button.builder} 대신 그대로 쓸 수 있다.
 */
public class MayhemButton extends Button {
	public enum Style {
		/** 일반 */
		NORMAL,
		/** 주요 동작(강조색) */
		PRIMARY,
		/** 탭: selected면 강조 */
		TAB,
		/** 위험 동작(초기화 등) */
		DANGER
	}

	private Style style = Style.NORMAL;
	private boolean selected;
	private Identifier icon;
	private int accent = MayhemUi.ACCENT;
	private boolean iconOnly;
	private String badge;

	protected MayhemButton(int x, int y, int width, int height, Component message, OnPress onPress) {
		super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
	}

	public static Builder builder(Component message, OnPress onPress) {
		return new Builder(message, onPress);
	}

	public MayhemButton style(Style style) {
		this.style = style;
		return this;
	}

	public MayhemButton selected(boolean selected) {
		this.selected = selected;
		return this;
	}

	public MayhemButton icon(Identifier icon) {
		this.icon = icon;
		return this;
	}

	/** 아이콘만 그린다(메시지는 내레이션·툴팁용으로 유지). */
	public MayhemButton iconOnly(boolean iconOnly) {
		this.iconOnly = iconOnly;
		return this;
	}

	/** 오른쪽 아래 작은 숫자 배지(예: 리롤권 비용). null이면 없음. */
	public MayhemButton badge(String badge) {
		this.badge = badge;
		return this;
	}

	public MayhemButton accent(int accent) {
		this.accent = accent;
		return this;
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor g) {
		int x = getX();
		int y = getY();
		int w = getWidth();
		int h = getHeight();
		boolean hot = active && (isHovered() || isFocused());
		int base = switch (style) {
			case PRIMARY -> MayhemUi.mix(accent, 0xFF000000, 0.62F);
			case DANGER -> 0xFF4A1C20;
			case TAB -> selected ? MayhemUi.mix(accent, 0xFF000000, 0.66F) : 0xFF1A1F28;
			case NORMAL -> 0xFF232933;
		};
		if (!active) {
			base = 0xFF191C22;
		} else if (hot) {
			base = MayhemUi.mix(base, 0xFFFFFFFF, 0.12F);
		}
		g.fill(x, y, x + w, y + h, MayhemUi.fade(base, alpha));
		MayhemUi.bevel(g, x, y, w, h, active ? 0x50FFFFFF : 0x20FFFFFF, 0x90000000);
		if (active && (hot || selected || style == Style.PRIMARY)) {
			int edge = style == Style.DANGER ? MayhemUi.DANGER : accent;
			g.fill(x, y + h - 2, x + w, y + h - 1, hot || selected ? edge : MayhemUi.withAlpha(edge, 0x90));
		}

		Font font = Minecraft.getInstance().font;
		Component label = iconOnly ? Component.empty() : getMessage();
		int textColor = !active ? MayhemUi.TEXT_MUTED : style == Style.TAB && !selected && !hot ? MayhemUi.TEXT_DIM
				: MayhemUi.TEXT;
		int contentWidth = font.width(label) + (icon != null ? (label.getString().isEmpty() ? 16 : 19) : 0);
		int cx = x + (w - contentWidth) / 2;
		if (icon != null) {
			MayhemUi.icon(g, icon, cx, y + (h - 16) / 2);
			cx += 19;
		}
		if (!label.getString().isEmpty()) {
			int maxWidth = w - 6 - (icon != null ? 19 : 0);
			String text = font.plainSubstrByWidth(label.getString(), maxWidth);
			if (text.length() < label.getString().length()) {
				g.text(font, text, Math.max(cx, x + 3), y + (h - 8) / 2, textColor);
			} else {
				g.text(font, label, cx, y + (h - 8) / 2, textColor);
			}
		}
		if (badge != null) {
			int bw = font.width(badge) + 3;
			g.fill(x + w - bw - 1, y + h - 10, x + w - 1, y + h - 1, 0xE0000000);
			g.text(font, badge, x + w - bw + 1, y + h - 9, active ? MayhemUi.GOLD : MayhemUi.TEXT_MUTED);
		}
	}

	public static class Builder extends Button.Builder<Builder> {
		private Style style = Style.NORMAL;
		private Identifier icon;
		private boolean selected;
		private Integer accent;

		protected Builder(Component message, OnPress onPress) {
			super(message, onPress);
		}

		public Builder style(Style style) {
			this.style = style;
			return this;
		}

		public Builder icon(Identifier icon) {
			this.icon = icon;
			return this;
		}

		public Builder selected(boolean selected) {
			this.selected = selected;
			return this;
		}

		public Builder accent(int accent) {
			this.accent = accent;
			return this;
		}

		@Override
		public MayhemButton build() {
			MayhemButton button = new MayhemButton(x, y, width, height, message, onPress);
			button.style(style).selected(selected).icon(icon);
			if (accent != null) {
				button.accent(accent);
			}
			if (tooltip != null) {
				button.setTooltip(tooltip);
			}
			return button;
		}
	}
}
