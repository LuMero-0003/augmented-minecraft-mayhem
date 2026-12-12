package com.mayhem.client.screen;

import com.mayhem.augment.AugmentIcons;
import com.mayhem.client.AugmentText;
import com.mayhem.client.ClientAugmentState;
import com.mayhem.client.fx.MayhemSounds;
import com.mayhem.client.ui.MayhemButton;
import com.mayhem.client.ui.MayhemUi;
import com.mayhem.network.AugmentStatePayload.SlotView;
import com.mayhem.network.GraveyardPayloads;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * 묘지 선택 창: 이번 게임에 나왔지만 고르지 않은 증강 전체를 칸으로 보여 준다(등급순, 이름 검색).
 * 칸을 클릭해 고른 뒤 "가져오기"로 확정하면 C2S {@code mayhem:graveyard_pick}을 보낸다. 판정은 서버가 한다.
 */
public class GraveyardScreen extends Screen {
	private static final int CELL_W = 118;
	private static final int CELL_H = 22;
	private static final int GAP = 4;

	private String query = "";
	private List<SlotView> visible = List.of();
	private @Nullable Identifier selected;
	private int scroll;
	private MayhemButton confirm;

	public GraveyardScreen() {
		super(Component.translatable("mayhem.screen.graveyard.title"));
	}

	private int columns() {
		return Math.max(1, Math.min(5, (width - 40 + GAP) / (CELL_W + GAP)));
	}

	private int gridWidth() {
		return columns() * (CELL_W + GAP) - GAP;
	}

	private int left() {
		return (width - gridWidth()) / 2;
	}

	private int gridTop() {
		return 58;
	}

	private int gridBottom() {
		return height - 36;
	}

	private int visibleRows() {
		return Math.max(1, (gridBottom() - gridTop()) / (CELL_H + GAP));
	}

	private int totalRows() {
		return (visible.size() + columns() - 1) / columns();
	}

	/** 서버 목록이 바뀌면 다시 계산한다. */
	public void refresh() {
		String q = query.trim().toLowerCase(Locale.ROOT);
		List<SlotView> list = new ArrayList<>();
		for (SlotView entry : ClientGraveyard.entries()) {
			if (q.isEmpty() || AugmentCard.name(entry.augment()).getString().toLowerCase(Locale.ROOT).contains(q)) {
				list.add(entry);
			}
		}
		visible = list;
		if (selected != null && visible.stream().noneMatch(e -> e.augment().equals(selected))) {
			selected = null;
		}
		scroll = Math.max(0, Math.min(scroll, totalRows() - visibleRows()));
		if (confirm != null) {
			confirm.active = selected != null;
		}
	}

	@Override
	protected void init() {
		EditBox search = new EditBox(font, width / 2 - 100, 36, 200, 16, title);
		search.setHint(Component.translatable("mayhem.admin.picker.search").withColor(MayhemUi.TEXT_MUTED));
		search.setValue(query);
		search.setResponder(value -> {
			query = value;
			scroll = 0;
			refresh();
		});
		addRenderableWidget(search);
		confirm = MayhemButton.builder(Component.translatable("mayhem.screen.graveyard.take"), b -> {
			if (selected != null) {
				MayhemSounds.pick();
				ClientPlayNetworking.send(new GraveyardPayloads.Pick(selected));
				selected = null;
				b.active = false;
			}
		}).bounds(width / 2 - 104, height - 28, 100, 20).style(MayhemButton.Style.PRIMARY).build();
		addRenderableWidget(confirm);
		addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.screen.augment.put_down"), b -> onClose())
				.bounds(width / 2 + 4, height - 28, 100, 20).build());
		refresh();
	}

	private @Nullable SlotView entryAt(double mx, double my) {
		if (mx < left() || my < gridTop() || my >= gridBottom()) {
			return null;
		}
		int col = (int) ((mx - left()) / (CELL_W + GAP));
		int row = (int) ((my - gridTop()) / (CELL_H + GAP)) + scroll;
		if (col >= columns() || (mx - left()) % (CELL_W + GAP) >= CELL_W) {
			return null;
		}
		int index = row * columns() + col;
		return index < visible.size() ? visible.get(index) : null;
	}

	/** 테스트용: 지금 보이는 목록. */
	public List<SlotView> visible() {
		return visible;
	}

	/** 테스트용·클릭: 고르기. */
	public void select(Identifier augment) {
		selected = augment;
		confirm.active = true;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.isLeftMouse()) {
			SlotView entry = entryAt(event.x(), event.y());
			if (entry != null) {
				MayhemSounds.select();
				select(entry.augment());
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
		scroll = Math.max(0, Math.min(scroll + (scrollY > 0 ? -1 : 1), totalRows() - visibleRows()));
		return true;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int x = left();
		MayhemUi.panel(g, x - 10, 8, gridWidth() + 20, height - 12);
		g.fill(x - 10, 8, x + gridWidth() + 10, 10, MayhemUi.ACCENT);
		g.centeredText(font, title, width / 2, 16, MayhemUi.TEXT);
		Component picks = Component.translatable("mayhem.screen.graveyard.picks", ClientGraveyard.picks(), visible.size());
		g.centeredText(font, picks, width / 2, 26, MayhemUi.TEXT_DIM);
		if (visible.isEmpty()) {
			g.centeredText(font, Component.translatable("mayhem.admin.picker.empty"), width / 2, gridTop() + 8,
					MayhemUi.TEXT_MUTED);
		}
		SlotView hover = entryAt(g.mouseX(), g.mouseY());
		int columns = columns();
		for (int row = 0; row < visibleRows(); row++) {
			for (int col = 0; col < columns; col++) {
				int index = (row + scroll) * columns + col;
				if (index >= visible.size()) {
					break;
				}
				SlotView entry = visible.get(index);
				int cx = x + col * (CELL_W + GAP);
				int cy = gridTop() + row * (CELL_H + GAP);
				int color = MayhemUi.tierColor(entry.tier());
				boolean isSelected = entry.augment().equals(selected);
				g.fill(cx, cy, cx + CELL_W, cy + CELL_H, isSelected ? MayhemUi.withAlpha(color, 0x60)
						: entry == hover ? 0x30FFFFFF : MayhemUi.PANEL_INSET);
				g.fill(cx, cy, cx + 2, cy + CELL_H, color);
				if (isSelected) {
					g.fill(cx, cy, cx + CELL_W, cy + 1, color);
					g.fill(cx, cy + CELL_H - 1, cx + CELL_W, cy + CELL_H, color);
				}
				ItemStack icon = entry.icon().map(AugmentIcons::stack).orElse(ItemStack.EMPTY);
				if (!icon.isEmpty()) {
					g.item(icon, cx + 4, cy + 3);
				}
				Component name = AugmentCard.name(entry.augment());
				g.text(font, font.plainSubstrByWidth(name.getString(), CELL_W - 26), cx + 23, cy + 7, color);
			}
		}
		if (totalRows() > visibleRows()) {
			int trackH = gridBottom() - gridTop();
			int barH = Math.max(10, trackH * visibleRows() / totalRows());
			int barY = gridTop() + (trackH - barH) * scroll / Math.max(1, totalRows() - visibleRows());
			g.fill(x + gridWidth() + 4, barY, x + gridWidth() + 6, barY + barH, MayhemUi.TEXT_MUTED);
		}
		super.extractRenderState(g);
		if (hover != null) {
			List<FormattedCharSequence> tooltip = new ArrayList<>();
			tooltip.add(AugmentCard.name(hover.augment()).copy().withColor(MayhemUi.tierColor(hover.tier()))
					.getVisualOrderText());
			for (Component line : AugmentText.descriptionLines(hover.augment(), ClientAugmentState.battleRoyale())) {
				tooltip.addAll(font.split(line, 220));
			}
			g.setTooltipForNextFrame(tooltip, g.mouseX(), g.mouseY());
		}
	}
}
