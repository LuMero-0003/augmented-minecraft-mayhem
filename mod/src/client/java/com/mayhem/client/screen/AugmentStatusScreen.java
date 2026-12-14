package com.mayhem.client.screen;

import com.mayhem.client.AugmentHud;
import com.mayhem.client.ClientAugmentState;
import com.mayhem.network.AugmentActionPayload;
import com.mayhem.network.AugmentRosterPayload;
import com.mayhem.network.AugmentRosterPayload.Stat;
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

	/** 목록 첫 줄 높이(제목 아래) */
	private static final int LIST_TOP = 64 + LINE + 2;

	private String selected;
	private int ticks;
	private int knownPlayers = -1;
	/** 보유 증강·시너지 목록 스크롤(줄 단위, 2026-12-12) */
	private int augmentScroll;
	private int synergyScroll;
	private int augmentRows;
	private int synergyRows;
	/** [몬스터] 탭(몬스터 진영 현황)을 보는 중. 탭은 진영 뽑기가 의미 있는 상황에서만 보인다. */
	private boolean monsters;
	private boolean knownFactionVisible;
	private int monsterScroll;
	private int monsterRows;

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
		knownFactionVisible = ClientAugmentState.faction().visible();
		if (!knownFactionVisible) {
			monsters = false;
		} else {
			addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.screen.status.tab.players"), b -> {
				monsters = false;
				rebuildWidgets();
			}).bounds(8, 4, 56, 16).style(MayhemButton.Style.TAB).selected(!monsters).build());
			addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.screen.status.tab.monsters"), b -> {
				monsters = true;
				rebuildWidgets();
			}).bounds(66, 4, 56, 16).style(MayhemButton.Style.TAB).selected(monsters).build());
		}
		int y = 30;
		for (AugmentRosterPayload.Entry entry : monsters ? List.<AugmentRosterPayload.Entry>of() : players) {
			Button button = MayhemButton.builder(Component.literal("    " + entry.name()), b -> {
				if (!entry.name().equals(selected)) {
					augmentScroll = 0;
					synergyScroll = 0;
				}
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
		if (ClientAugmentState.roster().players().size() != knownPlayers
				|| ClientAugmentState.faction().visible() != knownFactionVisible) {
			rebuildWidgets();
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		if (monsters) {
			MayhemUi.panel(graphics, 8, 26, width - 16, height - 32, MayhemUi.PANEL_SOFT);
			graphics.centeredText(font, title, width / 2, 10, MayhemUi.ACCENT);
			drawMonsters(graphics);
			super.extractRenderState(graphics);
			return;
		}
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
		if (minecraft.player != null && entry.name().equals(minecraft.player.getPlainTextName())) {
			drawStats(graphics, left + 172, 28, width - 10 - (left + 172));
		}

		int y = 64;
		graphics.text(font, Component.translatable("mayhem.screen.status.augments", entry.owned().size()), left, y,
				0xFFFFCC33);
		y += LINE + 2;
		if (entry.owned().isEmpty()) {
			graphics.text(font, Component.translatable("mayhem.screen.status.none"), left, y, 0xFF808080);
		}
		int rows = visibleRows();
		augmentRows = entry.owned().size();
		augmentScroll = clampScroll(augmentScroll, augmentRows);
		scrollbar(graphics, left + columnWidth - 6, augmentScroll, augmentRows);
		for (AugmentRosterPayload.Owned owned : entry.owned().subList(augmentScroll,
				Math.min(augmentRows, augmentScroll + rows))) {
			Identifier id = owned.augment();
			String key = "augment." + id.getNamespace() + "." + id.getPath();
			MutableComponent line = Component.translatable(key);
			if (owned.stacks() > 1) {
				line.append(" x" + owned.stacks());
			}
			int color = AugmentScreen.tierColor(owned.tier());
			int iconY = y;
			owned.icon().map(com.mayhem.augment.AugmentIcons::stack).ifPresent(item -> {
				var pose = graphics.pose();
				pose.pushMatrix();
				pose.translate(left, iconY - 2);
				pose.scale(0.625F, 0.625F);
				graphics.fakeItem(item, 0, 0);
				pose.popMatrix();
			});
			graphics.text(font, line, left + 13, y, color);
			List<Component> tip = new java.util.ArrayList<>();
			// 이름 옆 시너지 태그(2026-12-13 메모): 날 선 칼날 [검사] [전사]
			MutableComponent title = Component.translatable(key).withColor(color);
			for (String tag : owned.tags()) {
				boolean penalty = com.mayhem.client.AugmentText.PENALTY_SYNERGIES.contains(tag);
				title.append(Component.literal(" [").append(Component.translatable("synergy.mayhem." + tag)).append("]")
						.withColor(penalty ? com.mayhem.client.AugmentText.PENALTY : 0xFF8FD18F));
			}
			tip.add(title);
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
		// 2026-12-12: 켜진 시너지 → 보유 수가 많은 시너지 순. 단계는 현재 모드에서 켜질 수 있는 것만 숫자로
		boolean battleRoyale = ClientAugmentState.roster().battleRoyale();
		List<AugmentRosterPayload.Synergy> synergies = entry.synergies().stream()
				.sorted(java.util.Comparator.comparing((AugmentRosterPayload.Synergy s) ->
								!com.mayhem.client.AugmentText.EXCLUSIVE_SYNERGIES.contains(s.synergy().getPath()))
						.thenComparing(s -> !s.anyActive())
						.thenComparing(java.util.Comparator.comparingInt(AugmentRosterPayload.Synergy::count).reversed()))
				.toList();
		synergyRows = synergies.size();
		synergyScroll = clampScroll(synergyScroll, synergyRows);
		scrollbar(graphics, synergyLeft + columnWidth - 6, synergyScroll, synergyRows);
		for (AugmentRosterPayload.Synergy synergy : synergies.subList(synergyScroll,
				Math.min(synergyRows, synergyScroll + rows))) {
			Identifier id = synergy.synergy();
			String key = "synergy." + id.getNamespace() + "." + id.getPath();
			boolean active = synergy.anyActive();
			MutableComponent line = Component.translatable(key).append(" (" + synergy.count() + ")  ");
			// 누적 적용: 켜진 단계는 노랑, 꺼진 단계는 회색. 다른 모드 전용 단계는 숨긴다
			boolean first = true;
			for (AugmentRosterPayload.Step step : synergy.steps()) {
				if (step.mode() == (battleRoyale ? 1 : 2)) {
					continue;
				}
				line.append(Component.literal((first ? "" : " / ") + step.count())
						.withColor(step.active() ? com.mayhem.client.AugmentText.STEP_ACTIVE : 0xFF707070));
				first = false;
			}
			boolean penalty = com.mayhem.client.AugmentText.PENALTY_SYNERGIES.contains(id.getPath());
			boolean exclusive = com.mayhem.client.AugmentText.EXCLUSIVE_SYNERGIES.contains(id.getPath());
			graphics.text(font, line, synergyLeft, y, penalty ? com.mayhem.client.AugmentText.PENALTY
					: exclusive && active ? com.mayhem.client.AugmentText.EXCLUSIVE : active ? 0xFF8FD18F : 0xFFA0A0A0);
			List<Component> tip = new java.util.ArrayList<>();
			tip.add(Component.translatable(key).append(" (" + synergy.count() + ")")
					.withColor(penalty ? com.mayhem.client.AugmentText.PENALTY
							: exclusive ? com.mayhem.client.AugmentText.EXCLUSIVE : 0xFFFFFFFF));
			tip.addAll(com.mayhem.client.AugmentText.synergyLines(synergy, ClientAugmentState.roster().battleRoyale()));
			hoverTooltip(graphics, synergyLeft, y, columnWidth, tip);
			y += LINE;
		}
	}

	private static final Identifier ICON_HEART = Identifier.withDefaultNamespace("hud/heart/full");
	private static final Identifier ICON_CRIT_CHANCE = com.mayhem.Mayhem.id("icon/crit_chance");
	private static final Identifier ICON_CRIT_DAMAGE = com.mayhem.Mayhem.id("icon/crit_damage");

	private static final Identifier ICON_LUCK = com.mayhem.Mayhem.id("icon/luck");

	/**
	 * 내 능력치(2026-12-13 메모): 서버가 보낸 현재 속성 값(장비·든 무기·증강·시너지·버프 반영, 공격력은 지금 든 무기 기준).
	 * 바닐라는 공격력 등을 클라이언트에 동기화하지 않으므로 클라이언트 값을 쓰지 않는다. 이동 속도는 기본값(0.1) 대비 %.
	 * 칸 폭은 가장 긴 값에 맞춰 좁게, 4칸씩 두 줄. 마지막 칸은 행운(채광 | 낚시 | 전리품).
	 */
	private void drawStats(GuiGraphicsExtractor graphics, int x, int y, int w) {
		java.util.List<Float> s = ClientAugmentState.roster().selfStats();
		if (w < 120 || s.isEmpty()) {
			return;
		}
		String[] values = {
				number(Stat.MAX_HEALTH.of(s)),
				number(Stat.ATTACK_DAMAGE.of(s)),
				number(Stat.ARMOR.of(s)),
				number(Stat.ARMOR_TOUGHNESS.of(s)),
				Math.round(Stat.MOVEMENT_SPEED.of(s) / 0.1 * 100) + "%",
				Math.round(Stat.CRIT_CHANCE.of(s) * 100) + "%",
				"x" + String.format(java.util.Locale.ROOT, "%.2f", Stat.CRIT_DAMAGE.of(s)),
				"+" + number(Stat.MINING_LUCK.of(s)) + " | +" + number(Stat.FISHING_LUCK.of(s)) + " | +" + number(Stat.LOOT_LUCK.of(s)) };
		String[] keys = { "max_health", "attack_damage", "armor", "armor_toughness", "movement_speed", "crit_chance", "crit_damage", "luck" };
		int cell = 0;
		for (int i = 0; i < values.length - 1; i++) {
			cell = Math.max(cell, 13 + font.width(values[i]) + 8);
		}
		int perRow = Math.max(1, Math.min(4, w / cell));
		for (int i = 0; i < values.length; i++) {
			int cx = x + (i % perRow) * cell;
			int cy = y + (i / perRow) * 12;
			switch (i) {
				case 0 -> MayhemUi.icon(graphics, ICON_HEART, cx + 1, cy, 9);
				case 5 -> MayhemUi.icon(graphics, ICON_CRIT_CHANCE, cx, cy - 1, 11);
				case 6 -> MayhemUi.icon(graphics, ICON_CRIT_DAMAGE, cx, cy - 1, 11);
				case 7 -> MayhemUi.icon(graphics, ICON_LUCK, cx, cy - 1, 11);
				default -> {
					var item = new net.minecraft.world.item.ItemStack(switch (i) {
						case 1 -> net.minecraft.world.item.Items.IRON_SWORD;
						case 2 -> net.minecraft.world.item.Items.IRON_CHESTPLATE;
						case 3 -> net.minecraft.world.item.Items.DIAMOND_CHESTPLATE;
						default -> net.minecraft.world.item.Items.SUGAR;
					});
					var pose = graphics.pose();
					pose.pushMatrix();
					pose.translate(cx, cy - 1);
					pose.scale(0.6875F, 0.6875F);
					graphics.fakeItem(item, 0, 0);
					pose.popMatrix();
				}
			}
			graphics.text(font, Component.literal(values[i]), cx + 13, cy + 1, MayhemUi.TEXT);
			int mx = graphics.mouseX();
			int my = graphics.mouseY();
			int cellW = i == 7 ? 13 + font.width(values[i]) : cell;
			if (mx >= cx && mx < cx + cellW && my >= cy - 2 && my < cy + 10) {
				Component tip = i == 7
						? Component.translatable("mayhem.screen.status.stat.luck", number(Stat.MINING_LUCK.of(s)),
								number(Stat.FISHING_LUCK.of(s)), number(Stat.LOOT_LUCK.of(s)))
						: Component.translatable("mayhem.screen.status.stat." + keys[i]);
				java.util.List<net.minecraft.util.FormattedCharSequence> lines = new java.util.ArrayList<>();
				for (String part : tip.getString().split("\n")) {
					lines.addAll(font.split(Component.literal(part), 200));
				}
				graphics.setTooltipForNextFrame(lines, mx, my);
			}
		}
	}

	private static String number(double value) {
		return Math.abs(value - Math.round(value)) < 0.05 ? Long.toString(Math.round(value))
				: String.format(java.util.Locale.ROOT, "%.1f", value);
	}

	private int visibleRows() {
		return Math.max(1, (height - 10 - LIST_TOP) / LINE);
	}

	private int clampScroll(int scroll, int total) {
		return Math.max(0, Math.min(scroll, total - visibleRows()));
	}

	/** 목록이 넘칠 때만 오른쪽 가는 막대 */
	private void scrollbar(GuiGraphicsExtractor graphics, int x, int scroll, int total) {
		int rows = visibleRows();
		if (total <= rows) {
			return;
		}
		int trackH = rows * LINE;
		int barH = Math.max(10, trackH * rows / total);
		int barY = LIST_TOP + (trackH - barH) * scroll / Math.max(1, total - rows);
		graphics.fill(x, barY, x + 2, barY + barH, MayhemUi.TEXT_MUTED);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
		if (monsters) {
			monsterScroll = Math.max(0, Math.min(monsterScroll + (scrollY > 0 ? -1 : 1), monsterRows - 1));
			return true;
		}
		int left = LIST_WIDTH + 20;
		int columnWidth = (width - left - 10) / 2;
		int step = scrollY > 0 ? -1 : 1;
		if (mx >= left && mx < left + columnWidth) {
			augmentScroll = clampScroll(augmentScroll + step, augmentRows);
			return true;
		}
		if (mx >= left + columnWidth) {
			synergyScroll = clampScroll(synergyScroll + step, synergyRows);
			return true;
		}
		return super.mouseScrolled(mx, my, scrollX, scrollY);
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

	/** 테스트용: 진영 탭이 있는지, 몬스터 탭을 보는 중인지. */
	public boolean hasFactionTabs() {
		return knownFactionVisible;
	}

	public boolean showingMonsters() {
		return monsters;
	}

	/** 몬스터 탭: 요약 줄 + 그룹별(얼굴·이름·단련) 획득 증강(등급색), 봉인 증강(회색 취소선). 마우스를 올리면 설명. */
	private void drawMonsters(GuiGraphicsExtractor graphics) {
		var faction = ClientAugmentState.faction();
		int left = 16;
		int right = width - 16;
		long minutes = (faction.ticksToFloor() + 1199) / 1200;
		graphics.text(font, Component.translatable("mayhem.screen.status.monster.summary", faction.rounds(),
				number(faction.average()), faction.nextThreshold(), minutes), left, 32, MayhemUi.TEXT_DIM);
		int top = 46;
		int bottom = height - 10;
		graphics.enableScissor(8, top, width - 8, bottom);
		int y = top - monsterScroll * LINE;
		int rows = 0;
		List<Component> tooltip = null;
		int mx = graphics.mouseX();
		int my = graphics.mouseY();
		for (var group : faction.groups()) {
			com.mayhem.client.ui.MonsterFaces.draw(graphics, group.id(), left, y, 16, 0xFFFFFFFF);
			MutableComponent head = Component.translatable("monster_group." + group.id().getNamespace() + "." + group.id().getPath())
					.withStyle(net.minecraft.ChatFormatting.RED);
			if (group.forge() > 0) {
				head.append(Component.literal("  ")).append(Component.translatable("mayhem.screen.status.monster.forge", group.forge())
						.withStyle(net.minecraft.ChatFormatting.GOLD));
			}
			graphics.text(font, head, left + 22, y + 4, MayhemUi.TEXT);
			y += 20;
			rows += 2;
			int x = left + 22;
			List<Component> chips = new java.util.ArrayList<>();
			List<Identifier> ids = new java.util.ArrayList<>();
			for (int i = 0; i < group.owned().size(); i++) {
				var tier = i < group.tiers().size() ? group.tiers().get(i) : com.mayhem.augment.AugmentTier.IRON;
				chips.add(monsterAugmentName(group.owned().get(i)).withColor(MayhemUi.tierColor(tier)));
				ids.add(group.owned().get(i));
			}
			for (Identifier sealed : group.sealed()) {
				chips.add(monsterAugmentName(sealed).withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.STRIKETHROUGH));
				ids.add(sealed);
			}
			if (chips.isEmpty()) {
				graphics.text(font, Component.translatable("mayhem.screen.status.monster.none"), x, y, MayhemUi.TEXT_MUTED);
			}
			for (int i = 0; i < chips.size(); i++) {
				int w = font.width(chips.get(i));
				if (x + w > right && x > left + 22) {
					x = left + 22;
					y += LINE;
					rows++;
				}
				graphics.text(font, chips.get(i), x, y, MayhemUi.TEXT);
				if (mx >= x && mx < x + w && my >= y - 1 && my < y + LINE - 1 && my >= top && my < bottom) {
					tooltip = monsterAugmentTooltip(ids.get(i), i >= group.owned().size());
				}
				x += w + 10;
			}
			y += LINE + 6;
			rows++;
		}
		graphics.disableScissor();
		monsterRows = rows;
		if (tooltip != null) {
			List<net.minecraft.util.FormattedCharSequence> split = new java.util.ArrayList<>();
			for (Component line : tooltip) {
				split.addAll(font.split(line, 220));
			}
			graphics.setTooltipForNextFrame(split, mx, my);
		}
	}

	private static MutableComponent monsterAugmentName(Identifier id) {
		return Component.translatable("monster_augment." + id.getNamespace() + "." + id.getPath());
	}

	private static List<Component> monsterAugmentTooltip(Identifier id, boolean sealed) {
		List<Component> lines = new java.util.ArrayList<>();
		lines.add(monsterAugmentName(id).withStyle(net.minecraft.ChatFormatting.WHITE));
		for (String line : Component.translatable("monster_augment." + id.getNamespace() + "." + id.getPath() + ".desc")
				.getString().split("\n")) {
			lines.add(Component.literal(line).withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		if (sealed) {
			lines.add(Component.translatable("mayhem.screen.status.monster.sealed").withStyle(net.minecraft.ChatFormatting.GOLD));
		}
		return lines;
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
