package com.mayhem.client.screen;

import com.mayhem.shop.ShopEntry;

import com.mayhem.client.fx.MayhemSounds;
import com.mayhem.client.ui.MayhemButton;
import com.mayhem.client.ui.MayhemUi;
import com.mayhem.network.ShopActionPayload;
import com.mayhem.network.ShopStatePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** 증강 조각 상점. 목록·가격은 서버가 보내고, 구매 판정도 서버가 한다(버튼 비활성은 표시용). */
public class ShopScreen extends Screen {
	private static final int PANEL_WIDTH = 300;
	private static final int ROW = 30;
	private ShopStatePayload state;
	private int shownFragments = -1;

	public ShopScreen(ShopStatePayload state) {
		super(Component.translatable("mayhem.shop.title"));
		this.state = state;
	}

	public void update(ShopStatePayload state) {
		// 조각이 줄었으면 구매 성공으로 보고 효과음
		if (shownFragments >= 0 && state.fragments() < shownFragments) {
			MayhemSounds.buy();
		}
		this.state = state;
		rebuildWidgets();
	}

	private int left() {
		return width / 2 - PANEL_WIDTH / 2;
	}

	private int panelHeight() {
		return 46 + Math.max(1, state.entries().size()) * ROW + 34;
	}

	private int top() {
		return Math.max(6, (height - panelHeight()) / 2);
	}

	@Override
	protected void init() {
		shownFragments = state.fragments();
		int y = top() + 46;
		for (ShopStatePayload.Entry entry : state.entries()) {
			Identifier id = entry.id();
			boolean selling = entry.rewardType() == ShopEntry.Type.FRAGMENT;
			MayhemButton buy = MayhemButton.builder(selling ? Component.translatable("mayhem.shop.sell")
									: Component.translatable("mayhem.shop.buy", entry.cost()),
							b -> ClientPlayNetworking.send(new ShopActionPayload(ShopActionPayload.Action.BUY, id)))
					.bounds(left() + PANEL_WIDTH - 74, y + 4, 66, 20).icon(MayhemUi.ICON_FRAGMENT)
					.style(MayhemButton.Style.PRIMARY).accent(MayhemUi.FRAGMENT).build();
			buy.active = state.running() && state.fragments() >= entry.cost();
			addRenderableWidget(buy);
			y += ROW;
		}
		addRenderableWidget(MayhemButton.builder(Component.translatable("gui.done"), b -> onClose())
				.bounds(width / 2 - 40, top() + panelHeight() - 26, 80, 20).build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		int x = left();
		int top = top();
		MayhemUi.panel(graphics, x, top, PANEL_WIDTH, panelHeight());
		graphics.fill(x, top, x + PANEL_WIDTH, top + 2, MayhemUi.FRAGMENT);
		graphics.text(font, title, x + 10, top + 10, MayhemUi.TEXT);
		// 보유 조각(오른쪽 위)
		String owned = String.valueOf(state.fragments());
		int ow = font.width(owned) + 24;
		graphics.fill(x + PANEL_WIDTH - ow - 10, top + 6, x + PANEL_WIDTH - 10, top + 22, MayhemUi.PANEL_INSET);
		MayhemUi.icon(graphics, MayhemUi.ICON_FRAGMENT, x + PANEL_WIDTH - ow - 7, top + 6);
		graphics.text(font, owned, x + PANEL_WIDTH - ow + 11, top + 10, MayhemUi.FRAGMENT);
		graphics.text(font, Component.translatable("mayhem.shop.subtitle"), x + 10, top + 24, MayhemUi.TEXT_MUTED);
		graphics.fill(x + 6, top + 38, x + PANEL_WIDTH - 6, top + 39, 0x30FFFFFF);

		int y = top + 46;
		if (state.entries().isEmpty()) {
			graphics.centeredText(font, Component.translatable("mayhem.shop.empty"), width / 2, y + 10, MayhemUi.TEXT_MUTED);
		}
		for (ShopStatePayload.Entry entry : state.entries()) {
			boolean affordable = state.running() && state.fragments() >= entry.cost();
			graphics.fill(x + 6, y, x + PANEL_WIDTH - 6, y + ROW - 2, affordable ? 0x18FFFFFF : 0x10000000);
			// 아이콘 칸
			graphics.fill(x + 10, y + 3, x + 32, y + 25, MayhemUi.PANEL_INSET);
			MayhemUi.bevel(graphics, x + 10, y + 3, 22, 22, 0x90000000, 0x30FFFFFF);
			if (!entry.icon().isEmpty()) {
				graphics.fakeItem(entry.icon(), x + 13, y + 6);
			} else {
				MayhemUi.icon(graphics, switch (entry.rewardType()) {
					case TOKEN, GRAVEYARD -> MayhemUi.ICON_TOKEN;
					case XP -> MayhemUi.ICON_XP;
					case REROLL -> MayhemUi.ICON_TICKET;
					case ITEM, FRAGMENT -> MayhemUi.ICON_FRAGMENT;
				}, x + 13, y + 6);
			}
			graphics.text(font, entry.name(), x + 38, y + 5, affordable ? MayhemUi.TEXT : MayhemUi.TEXT_DIM);
			graphics.text(font, entry.reward(), x + 38, y + 16, MayhemUi.TEXT_MUTED);
			y += ROW;
		}
		if (!state.running()) {
			graphics.centeredText(font, Component.translatable("mayhem.augment.result.not_running"), width / 2,
					top + panelHeight() - 40, MayhemUi.DANGER);
		}
		super.extractRenderState(graphics);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** 연 단축키를 한 번 더 누르면 닫는다. */
	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		return ScreenToggle.closeOnKey(this, event, com.mayhem.client.AugmentKeys.SHOP) || super.keyPressed(event);
	}
}
