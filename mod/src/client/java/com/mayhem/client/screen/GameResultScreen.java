package com.mayhem.client.screen;

import com.mayhem.client.ui.MayhemButton;
import com.mayhem.client.ui.MayhemUi;
import com.mayhem.network.AugmentRosterPayload;
import com.mayhem.network.GameResultPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

/** 게임 종료 결과 화면(서버 GameResultPayload 표시 전용). 승자 → 처치 순으로 서버가 정렬해 보낸다. */
public class GameResultScreen extends Screen {
	private static final int ROW = 22;
	private static final int TOP = 58;
	private final GameResultPayload result;

	public GameResultScreen(GameResultPayload result) {
		super(Component.translatable("mayhem.result.title"));
		this.result = result;
	}

	@Override
	protected void init() {
		addRenderableWidget(MayhemButton.builder(Component.translatable("gui.done"), b -> onClose())
				.bounds(width / 2 - 50, height - 26, 100, 20).style(MayhemButton.Style.PRIMARY).build());
	}

	public GameResultPayload result() {
		return result;
	}

	private int tableLeft() {
		return Math.max(6, width / 2 - 200);
	}

	private int visibleRows() {
		return Math.max(1, (height - TOP - 36) / ROW);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		int left = tableLeft();
		int tableWidth = width - left * 2;
		MayhemUi.panel(graphics, left - 4, 24, tableWidth + 8, height - 24 - 32, MayhemUi.PANEL);
		graphics.centeredText(font, title, width / 2, 8, MayhemUi.GOLD);
		graphics.centeredText(font, result.headline(), width / 2, 30, MayhemUi.TEXT);
		long minutes = result.durationTicks() / 1200;
		long seconds = result.durationTicks() / 20 % 60;
		graphics.centeredText(font, Component.translatable("mayhem.result.duration",
				Component.translatable(result.battleRoyale() ? "mayhem.result.mode.br" : "mayhem.result.mode.survival"),
				String.format("%d:%02d", minutes, seconds)), width / 2, 42, MayhemUi.TEXT_DIM);

		// 열: 머리·이름 | 처치 | (PVP) | 사망 | 레벨 | 증강
		int colKills = left + 124;
		int colPvp = colKills + 42;
		int colDeaths = result.battleRoyale() ? colPvp + 42 : colPvp;
		int colLevel = colDeaths + 44;
		int colAugments = colLevel + 30;
		int header = TOP - 2;
		graphics.text(font, Component.translatable("mayhem.result.col.mob_kills"), colKills, header, MayhemUi.TEXT_MUTED);
		if (result.battleRoyale()) {
			graphics.text(font, Component.translatable("mayhem.result.col.player_kills"), colPvp, header, MayhemUi.TEXT_MUTED);
		}
		graphics.text(font, Component.translatable("mayhem.result.col.deaths"), colDeaths, header, MayhemUi.TEXT_MUTED);
		graphics.text(font, Component.translatable("mayhem.result.col.level"), colLevel, header, MayhemUi.TEXT_MUTED);
		graphics.text(font, Component.translatable("mayhem.result.col.augments"), colAugments, header, MayhemUi.TEXT_MUTED);

		int y = TOP + 10;
		int shown = Math.min(result.players().size(), visibleRows());
		for (int i = 0; i < shown; i++) {
			GameResultPayload.Entry entry = result.players().get(i);
			if (entry.winner()) {
				graphics.fill(left - 2, y - 2, left + tableWidth + 2, y + ROW - 4, 0x40FFCC33);
			}
			MayhemUi.face(graphics, entry.name(), left, y, 16);
			int nameColor = entry.winner() ? MayhemUi.GOLD : MayhemUi.TEXT;
			String name = (entry.winner() ? "★ " : "") + entry.name();
			graphics.text(font, font.plainSubstrByWidth(name, colKills - left - 26), left + 20, y + 4, nameColor);
			graphics.text(font, Integer.toString(entry.mobKills()), colKills, y + 4, MayhemUi.TEXT);
			if (result.battleRoyale()) {
				graphics.text(font, Integer.toString(entry.playerKills()), colPvp, y + 4, MayhemUi.TEXT);
			}
			graphics.text(font, Integer.toString(entry.deaths()), colDeaths, y + 4, MayhemUi.TEXT);
			graphics.text(font, entry.level() < 0 ? "-" : Integer.toString(entry.level()), colLevel, y + 4, MayhemUi.TEXT);
			drawAugments(graphics, entry, colAugments, y + 4, left + tableWidth - colAugments);
			y += ROW;
		}
		if (shown < result.players().size()) {
			graphics.text(font, Component.translatable("mayhem.result.more", result.players().size() - shown),
					left, y, MayhemUi.TEXT_MUTED);
		}
		super.extractRenderState(graphics);
	}

	/** 보유 증강을 등급 색 칸으로 나열하고, 칸 위에 마우스를 올리면 이름을 보여 준다. */
	private void drawAugments(GuiGraphicsExtractor graphics, GameResultPayload.Entry entry, int x, int y, int maxWidth) {
		if (entry.owned().isEmpty()) {
			graphics.text(font, "-", x, y, MayhemUi.TEXT_MUTED);
			return;
		}
		int cell = 9;
		int perRow = Math.max(1, maxWidth / cell);
		int i = 0;
		for (AugmentRosterPayload.Owned owned : entry.owned()) {
			if (i >= perRow) {
				graphics.text(font, "+" + (entry.owned().size() - i), x + i * cell - cell, y, MayhemUi.TEXT_DIM);
				break;
			}
			int cx = x + i * cell;
			graphics.fill(cx, y, cx + cell - 2, y + cell - 2, AugmentScreen.tierColor(owned.tier()));
			int mx = graphics.mouseX();
			int my = graphics.mouseY();
			if (mx >= cx && mx < cx + cell && my >= y && my < y + cell) {
				Identifier id = owned.augment();
				MutableComponent text = Component.translatable("augment." + id.getNamespace() + "." + id.getPath());
				if (owned.stacks() > 1) {
					text.append(" x" + owned.stacks());
				}
				graphics.setTooltipForNextFrame(font.split(text, 200), mx, my);
			}
			i++;
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
