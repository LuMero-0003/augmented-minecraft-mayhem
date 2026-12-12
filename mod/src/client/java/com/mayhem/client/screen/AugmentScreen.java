package com.mayhem.client.screen;

import com.mayhem.augment.AugmentTier;
import com.mayhem.client.ClientAugmentState;
import com.mayhem.client.ClientSettings;
import com.mayhem.client.fx.MayhemSounds;
import com.mayhem.client.ui.MayhemButton;
import com.mayhem.client.ui.MayhemUi;
import com.mayhem.network.AugmentActionPayload;
import com.mayhem.network.AugmentStatePayload;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * 증강 선택 화면(카드형). 카드를 클릭하면 선택, 카드 아래 아이콘으로 리롤, 하단 중앙에서 내려놓기.
 * 표시와 요청 전송만 하고 판정은 서버가 한다. 닫아도(내려놓기) 후보는 서버에 남아 다시 열 수 있다.
 */
public class AugmentScreen extends Screen {
	private static final int GAP = 14;

	/** 카드 펼침 애니메이션 기준 시각(새 후보가 열릴 때만 갱신). */
	private long openedAt = MayhemUi.now();
	private AugmentTier openedTier;
	/** 칸별 마지막 증강 id와 리롤(뒤집기) 시작 시각 */
	private final Map<Integer, Identifier> lastAugments = new HashMap<>();
	private final Map<Integer, Long> flipStarted = new HashMap<>();

	public AugmentScreen() {
		super(Component.translatable("mayhem.screen.augment.title"));
	}

	public static int tierColor(AugmentTier tier) {
		return MayhemUi.tierColor(tier);
	}

	/** 서버 상태가 바뀌면 카드·버튼을 다시 만든다. */
	public void refresh() {
		init(width, height);
	}

	/** 카드 장 수: 기본 3장 기준 크기, 4장 이상이면 화면에 다 들어가도록 줄인다(가운데 정렬). */
	private int cardCount() {
		return Math.max(1, ClientAugmentState.offer().map(o -> o.slots().size()).orElse(3));
	}

	private int cardWidth() {
		int columns = Math.max(3, cardCount());
		return Math.clamp((width - 40 - GAP * (columns - 1)) / columns, Math.min(90, (width - 40) / columns - GAP), 150);
	}

	private int cardHeight() {
		// 아래 리롤 버튼(카드 밑 6~28)·내려놓기 버튼(height-26)과 겹치지 않는 최대 높이
		return Math.clamp(height - 102, 120, 200);
	}

	private int cardsLeft() {
		int count = cardCount();
		return (width - (cardWidth() * count + GAP * (count - 1))) / 2;
	}

	private int cardsTop() {
		return Math.max(44, (height - cardHeight() - 56) / 2 + 12);
	}

	@Override
	protected void init() {
		Optional<AugmentStatePayload.OfferView> offer = ClientAugmentState.offer();
		List<AugmentStatePayload.SlotView> slots = offer.map(AugmentStatePayload.OfferView::slots).orElse(List.of());
		AugmentTier tier = offer.map(AugmentStatePayload.OfferView::tier).orElse(AugmentTier.IRON);
		// 새 후보(등급이 바뀌었거나 처음)일 때만 펼침 애니메이션을 다시 시작한다
		if (openedTier != tier || lastAugments.isEmpty()) {
			openedAt = MayhemUi.now();
			openedTier = tier;
			lastAugments.clear();
			flipStarted.clear();
		}
		int cardWidth = cardWidth();
		int cardHeight = cardHeight();
		int top = cardsTop();
		for (int i = 0; i < slots.size(); i++) {
			int slot = i;
			AugmentStatePayload.SlotView view = slots.get(i);
			Identifier previous = lastAugments.put(i, view.augment());
			if (previous != null && !previous.equals(view.augment())) {
				flipStarted.put(i, MayhemUi.now());
				MayhemSounds.reroll();
			}
			int x = cardsLeft() + i * (cardWidth + GAP);
			addRenderableWidget(new AugmentCard(x, top, cardWidth, cardHeight, i, view.tier(), view, openedAt,
					flipStarted.getOrDefault(i, 0L), s -> {
						MayhemSounds.pick();
						send(AugmentActionPayload.Action.PICK, s);
					}));
			// 카드마다 무료 1회, 그 뒤로는 후보 공용 무료 리롤 → 리롤권 순(판정은 서버)
			int bonusRerolls = offer.map(AugmentStatePayload.OfferView::bonusRerolls).orElse(0);
			boolean needsTicket = view.rerolled() && bonusRerolls <= 0;
			MayhemButton reroll = MayhemButton.builder(Component.translatable("mayhem.screen.augment.reroll"),
							b -> send(AugmentActionPayload.Action.REROLL, slot))
					.bounds(x + cardWidth / 2 - 11, top + cardHeight + 6, 22, 22).icon(MayhemUi.ICON_REROLL).build()
					.iconOnly(true).badge(needsTicket ? "1" : null);
			reroll.setTooltip(Tooltip.create(needsTicket
					? Component.translatable("mayhem.screen.augment.reroll_ticket_tooltip", ClientAugmentState.rerolls())
					: view.rerolled()
							? Component.translatable("mayhem.screen.augment.reroll_bonus_tooltip", bonusRerolls)
							: Component.translatable("mayhem.screen.augment.reroll_free_tooltip", ClientAugmentState.rerolls())));
			reroll.active = !needsTicket || ClientAugmentState.rerolls() > 0;
			// 에메랄드(히든) 카드는 리롤할 수 없다
			if (offer.map(AugmentStatePayload.OfferView::canReroll).orElse(true)) {
				addRenderableWidget(reroll);
			}
		}
		addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.screen.augment.put_down"),
				b -> onClose()).bounds(width / 2 - 50, height - 26, 100, 20).style(MayhemButton.Style.PRIMARY).build());
		// 오른쪽 위: 포기(조각 받기)·연출 설정 — 카드와 하단 중앙 버튼을 가리지 않는 모서리
		int forfeitValue = offer.map(AugmentStatePayload.OfferView::forfeitValue).orElse(0);
		MayhemButton forfeit = MayhemButton.builder(Component.translatable("mayhem.screen.augment.forfeit", forfeitValue),
						b -> {
							MayhemSounds.forfeit();
							send(AugmentActionPayload.Action.FORFEIT, 0);
						})
				.bounds(width - 90, 4, 86, 16).icon(MayhemUi.ICON_FRAGMENT).style(MayhemButton.Style.DANGER).build();
		forfeit.setTooltip(Tooltip.create(Component.translatable("mayhem.screen.augment.forfeit_tooltip", forfeitValue)));
		addRenderableWidget(forfeit);
		MayhemButton fx = MayhemButton.builder(postEffectLabel(), button -> {
			ClientSettings settings = ClientSettings.get();
			settings.postEffectLevel = settings.postEffectLevel.next();
			ClientSettings.save();
			button.setMessage(postEffectLabel());
		}).bounds(width - 90, 22, 86, 16).build();
		fx.setTooltip(Tooltip.create(Component.translatable("mayhem.settings.post_effect_tooltip")));
		addRenderableWidget(fx);
	}

	private static Component postEffectLabel() {
		return Component.translatable("mayhem.settings.post_effect_short",
				Component.translatable(ClientSettings.get().postEffectLevel.translationKey()));
	}

	private static void send(AugmentActionPayload.Action action, int slot) {
		ClientPlayNetworking.send(new AugmentActionPayload(action, slot));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		ClientAugmentState.offer().ifPresent(offer -> {
			int color = MayhemUi.tierColor(offer.tier());
			float t = MayhemUi.easeOut((MayhemUi.now() - openedAt) / 500F);
			// 제목: 등급 색 장식선 사이에 "<등급> 증강"
			Component header = Component.translatable("mayhem.screen.augment.header",
					Component.translatable(offer.tier().translationKey()));
			int headerY = cardsTop() - 30;
			int hw = font.width(header);
			// 장식선은 모서리 버튼·현황과 겹치지 않을 만큼만
			int line = (int) (Math.clamp(width / 2 - hw / 2 - 8 - 100, 0, 60) * t);
			graphics.fill(width / 2 - hw / 2 - 8 - line, headerY + 4, width / 2 - hw / 2 - 8, headerY + 5, color);
			graphics.fill(width / 2 + hw / 2 + 8, headerY + 4, width / 2 + hw / 2 + 8 + line, headerY + 5, color);
			graphics.centeredText(font, header, width / 2, headerY, color);
			graphics.centeredText(font, Component.translatable("mayhem.screen.augment.subtitle"), width / 2,
					headerY + 12, MayhemUi.TEXT_DIM);
		});
		// 보유 현황(왼쪽 위)
		MayhemUi.panel(graphics, 4, 4, 92, 16, MayhemUi.PANEL_SOFT);
		counter(graphics, MayhemUi.ICON_TOKEN, ClientAugmentState.tokens(), 7, 7, MayhemUi.GOLD,
				"mayhem.screen.augment.tokens");
		counter(graphics, MayhemUi.ICON_FRAGMENT, ClientAugmentState.fragments(), 37, 7, MayhemUi.FRAGMENT,
				"mayhem.shop.fragments");
		counter(graphics, MayhemUi.ICON_TICKET, ClientAugmentState.rerolls(), 67, 7, MayhemUi.ACCENT,
				"mayhem.screen.augment.reroll_tickets");
		super.extractRenderState(graphics);
	}

	private void counter(GuiGraphicsExtractor graphics, Identifier icon, int value, int x, int y, int color,
			String tooltipKey) {
		MayhemUi.icon(graphics, icon, x, y - 1, 12);
		graphics.text(font, String.valueOf(value), x + 16, y + 1, color);
		if (graphics.mouseX() >= x && graphics.mouseX() < x + 28 && graphics.mouseY() >= y - 1
				&& graphics.mouseY() < y + 11) {
			graphics.setTooltipForNextFrame(font, Component.translatable(tooltipKey, value), graphics.mouseX(),
					graphics.mouseY());
		}
	}

	/** 블러 대신 어두운 그라데이션을 써서 뒤의 등급 등장 연출(후처리)이 보이게 한다. */
	@Override
	public void extractBackground(GuiGraphicsExtractor graphics) {
		graphics.fillGradient(0, 0, width, height, 0xA0050608, 0xD0050608);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** 연 단축키를 한 번 더 누르면 닫는다. */
	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		return ScreenToggle.closeOnKey(this, event, com.mayhem.client.AugmentKeys.OPEN) || super.keyPressed(event);
	}
}
