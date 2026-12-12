package com.mayhem.client.screen;

import com.mayhem.client.AugmentHud;
import com.mayhem.client.ClientAugmentState;
import com.mayhem.network.AugmentActionPayload;
import com.mayhem.network.AugmentRosterPayload;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import com.mayhem.client.ui.MayhemButton;
import com.mayhem.client.ui.MayhemUi;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

/**
 * 보유 현황 화면: 왼쪽 플레이어 목록, 오른쪽에 선택한 플레이어의 증강 레벨·보유 증강·시너지.
 * 서버에 목록을 요청하고 열려 있는 동안 2초마다 갱신한다. 설명은 마우스를 올리면 툴팁으로 보인다.
 */
public class AugmentStatusScreen extends Screen {
	public static final int LIST_WIDTH = 100;
	private static final int REFRESH_TICKS = 40;
	private static final int LINE = 12;

	private String selected;
	private int ticks;
	private int knownPlayers = -1;

	public AugmentStatusScreen() {
		super(Component.translatable("mayhem.screen.status.title"));
	}

	@Override
	protected void init() {
		List<AugmentRosterPayload.Entry> players = ClientAugmentState.roster().players();
		knownPlayers = players.size();
		if (selected == null && minecraft.player != null) {
			selected = minecraft.player.getPlainTextName();
		}
		int y = 30;
		for (AugmentRosterPayload.Entry entry : players) {
			Button button = MayhemButton.builder(Component.literal("    " + entry.name()), b -> {
				selected = entry.name();
				rebuildWidgets();
			}).bounds(8, y, LIST_WIDTH, 18).style(MayhemButton.Style.TAB).selected(entry.name().equals(selected)).build();
			addRenderableWidget(button);
			y += 20;
		}
		if (ticks == 0) {
			requestRoster();
		}
	}

	private static void requestRoster() {
		ClientPlayNetworking.send(new AugmentActionPayload(AugmentActionPayload.Action.ROSTER, 0));
	}

	@Override
	public void tick() {
		if (++ticks % REFRESH_TICKS == 0) {
			requestRoster();
		}
		if (ClientAugmentState.roster().players().size() != knownPlayers) {
			rebuildWidgets();
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		MayhemUi.panel(graphics, LIST_WIDTH + 14, 26, width - LIST_WIDTH - 20, height - 32, MayhemUi.PANEL_SOFT);
		graphics.centeredText(font, title, width / 2, 10, MayhemUi.ACCENT);
		ClientAugmentState.roster().players().stream()
				.filter(entry -> entry.name().equals(selected)).findFirst()
				.ifPresent(entry -> drawEntry(graphics, entry));
		super.extractRenderState(graphics);
		int y = 30;
		for (AugmentRosterPayload.Entry entry : ClientAugmentState.roster().players()) {
			MayhemUi.face(graphics, entry.name(), 11, y + 1, 16);
			y += 20;
		}
	}

	private void drawEntry(GuiGraphicsExtractor graphics, AugmentRosterPayload.Entry entry) {
		int left = LIST_WIDTH + 20;
		int columnWidth = (width - left - 10) / 2;
		MayhemUi.face(graphics, entry.name(), left, 28, 12);
		graphics.text(font, Component.literal(entry.name()), left + 16, 30, 0xFFFFFFFF);
		// A12: 배틀로얄 공개 범위에 따라 서버가 정보를 빼고 보낸다
		if (entry.visibility() == com.mayhem.game.RosterVisibility.HIDDEN) {
			graphics.text(font, Component.translatable("mayhem.screen.status.hidden"), left, 48, 0xFF808080);
			return;
		}
		boolean namesOnly = entry.visibility() == com.mayhem.game.RosterVisibility.NAMES;
		if (namesOnly) {
			graphics.text(font, Component.translatable("mayhem.screen.status.names_only"), left, 46, 0xFF808080);
		} else {
			AugmentHud.drawXpBar(graphics, minecraft, entry.xp(), left, 44, 160);
		}

		int y = 64;
		graphics.text(font, Component.translatable("mayhem.screen.status.augments", entry.owned().size()), left, y,
				0xFFFFCC33);
		y += LINE + 2;
		if (entry.owned().isEmpty()) {
			graphics.text(font, Component.translatable("mayhem.screen.status.none"), left, y, 0xFF808080);
		}
		for (AugmentRosterPayload.Owned owned : entry.owned()) {
			Identifier id = owned.augment();
			String key = "augment." + id.getNamespace() + "." + id.getPath();
			MutableComponent line = Component.translatable(key);
			if (owned.stacks() > 1) {
				line.append(" x" + owned.stacks());
			}
			int color = AugmentScreen.tierColor(owned.tier());
			int iconY = y;
			owned.icon().flatMap(net.minecraft.core.registries.BuiltInRegistries.ITEM::getOptional).ifPresent(item -> {
				var pose = graphics.pose();
				pose.pushMatrix();
				pose.translate(left, iconY - 2);
				pose.scale(0.625F, 0.625F);
				graphics.fakeItem(new net.minecraft.world.item.ItemStack(item), 0, 0);
				pose.popMatrix();
			});
			graphics.text(font, line, left + 13, y, color);
			List<Component> tip = new java.util.ArrayList<>();
			tip.add(Component.translatable(key).withColor(color));
			boolean self = minecraft.player != null && entry.name().equals(minecraft.player.getPlainTextName());
			if (owned.tier() == com.mayhem.augment.AugmentTier.EMERALD && !self) {
				// 에메랄드(히든) 증강의 효과는 본인에게만 보인다
				tip.add(Component.translatable("mayhem.screen.status.emerald_hidden").withColor(0xFF808080));
			} else {
				tip.addAll(com.mayhem.client.AugmentText.descriptionLines(id, ClientAugmentState.roster().battleRoyale()));
			}
			hoverTooltip(graphics, left, y, columnWidth, tip);
			y += LINE;
		}

		if (namesOnly) {
			return;
		}
		int synergyLeft = left + columnWidth;
		y = 64;
		graphics.text(font, Component.translatable("mayhem.screen.status.synergies"), synergyLeft, y, 0xFF8FD18F);
		y += LINE + 2;
		if (entry.synergies().isEmpty()) {
			graphics.text(font, Component.translatable("mayhem.screen.status.none"), synergyLeft, y, 0xFF808080);
		}
		for (AugmentRosterPayload.Synergy synergy : entry.synergies()) {
			Identifier id = synergy.synergy();
			String key = "synergy." + id.getNamespace() + "." + id.getPath();
			boolean active = synergy.anyActive();
			MutableComponent line = Component.translatable(key).append(" (" + synergy.count() + ")  ");
			// 누적 적용: 켜진 단계는 노랑, 꺼진 단계는 회색. 모드 전용 단계는 BR/야생 표시
			for (int i = 0; i < synergy.steps().size(); i++) {
				AugmentRosterPayload.Step step = synergy.steps().get(i);
				String mark = step.mode() == 2 ? "BR" : step.mode() == 1 ? "S" : "";
				line.append(Component.literal((i > 0 ? " / " : "") + step.count() + mark)
						.withColor(step.active() ? com.mayhem.client.AugmentText.STEP_ACTIVE : 0xFF707070));
			}
			boolean penalty = com.mayhem.client.AugmentText.PENALTY_SYNERGIES.contains(id.getPath());
			graphics.text(font, line, synergyLeft, y, penalty ? com.mayhem.client.AugmentText.PENALTY
					: active ? 0xFF8FD18F : 0xFFA0A0A0);
			List<Component> tip = new java.util.ArrayList<>();
			tip.add(Component.translatable(key).append(" (" + synergy.count() + ")")
					.withColor(penalty ? com.mayhem.client.AugmentText.PENALTY : 0xFFFFFFFF));
			tip.addAll(com.mayhem.client.AugmentText.synergyLines(synergy, ClientAugmentState.roster().battleRoyale()));
			hoverTooltip(graphics, synergyLeft, y, columnWidth, tip);
			y += LINE;
		}
	}

	/** 첫 줄(제목) 아래에 한 줄씩, 긴 줄은 접는다. */
	private void hoverTooltip(GuiGraphicsExtractor graphics, int x, int y, int w, List<Component> lines) {
		int mx = graphics.mouseX();
		int my = graphics.mouseY();
		if (mx >= x && mx < x + w && my >= y - 1 && my < y + LINE - 1) {
			List<net.minecraft.util.FormattedCharSequence> split = new java.util.ArrayList<>();
			for (Component line : lines) {
				if (!line.getString().isEmpty()) {
					split.addAll(font.split(line, 220));
				}
			}
			graphics.setTooltipForNextFrame(split, mx, my);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** 연 단축키를 한 번 더 누르면 닫는다. */
	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		return ScreenToggle.closeOnKey(this, event, com.mayhem.client.AugmentKeys.STATUS) || super.keyPressed(event);
	}
}
