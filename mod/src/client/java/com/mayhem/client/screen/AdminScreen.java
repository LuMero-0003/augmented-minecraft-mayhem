package com.mayhem.client.screen;

import com.mayhem.augment.FragmentRules;
import com.mayhem.augment.TierWeights;
import com.mayhem.augment.XpRules;
import com.mayhem.game.BattleRoyaleSettings;
import com.mayhem.game.ClearCondition;
import com.mayhem.game.ClearSettings;
import com.mayhem.game.GamePhase;
import com.mayhem.monster.MonsterRules;
import com.mayhem.network.AdminActionPayload;
import com.mayhem.network.AdminActionPayload.Action;
import com.mayhem.network.AdminSettings;
import com.mayhem.network.AdminStatePayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import com.mayhem.client.ui.MayhemButton;
import com.mayhem.client.ui.MayhemUi;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * 관리자 메뉴(게임마스터 전용). 표시·입력만 하고 모든 변경은 서버가 권한·범위를 검증해 적용한 뒤 상태를 다시 보낸다.
 * 수치 입력은 탭을 옮겨도 유지되며, [적용]을 누르면 증강·몬스터 탭의 수치를 한 번에 보낸다.
 */
public class AdminScreen extends Screen {
	public enum Tab {
		GAME,
		SETTINGS,
		CLEAR,
		AUGMENT,
		MONSTER,
		PLAYERS,
		BATTLE_ROYALE,
		/** 배틀로얄 진행·조각 규칙(2026-12-14) */
		BR_RULES;

		Component label() {
			return Component.translatable("mayhem.admin.tab." + name().toLowerCase(Locale.ROOT));
		}
	}

	/** 수치 입력 칸 정의. column 0/1은 화면 좌우 열. */
	private record Field(String key, Tab tab, int column, Function<AdminSettings, String> read) {
	}

	private static final int ROW = 22;
	private static final int TOP = 56;

	private static final List<Field> FIELDS = List.of(
			new Field("tier.iron", Tab.AUGMENT, 0, s -> str(s.tierWeights().iron())),
			new Field("tier.gold", Tab.AUGMENT, 0, s -> str(s.tierWeights().gold())),
			new Field("tier.diamond", Tab.AUGMENT, 0, s -> str(s.tierWeights().diamond())),
			new Field("fragment.iron", Tab.AUGMENT, 0, s -> str(s.fragmentRules().iron())),
			new Field("fragment.gold", Tab.AUGMENT, 0, s -> str(s.fragmentRules().gold())),
			new Field("fragment.diamond", Tab.AUGMENT, 0, s -> str(s.fragmentRules().diamond())),
			new Field("xp.start_tokens", Tab.AUGMENT, 0, s -> str(s.xpRules().startTokens())),
			new Field("xp.multiplier_percent", Tab.AUGMENT, 0, s -> str(s.xpRules().multiplierPercent())),
			new Field("xp.hostile_kill", Tab.AUGMENT, 1, s -> str(s.xpRules().hostileKill())),
			new Field("xp.passive_kill", Tab.AUGMENT, 1, s -> str(s.xpRules().passiveKill())),
			new Field("xp.ore_mined", Tab.AUGMENT, 1, s -> str(s.xpRules().oreMined())),
			new Field("xp.advancement", Tab.AUGMENT, 1, s -> str(s.xpRules().advancement())),
			new Field("xp.advancement_challenge", Tab.AUGMENT, 1, s -> str(s.xpRules().advancementChallenge())),
			new Field("xp.chest_opened", Tab.AUGMENT, 1, s -> str(s.xpRules().chestOpened())),
			new Field("xp.level_base", Tab.AUGMENT, 1, s -> str(s.xpRules().levelBase())),
			new Field("xp.level_step", Tab.AUGMENT, 1, s -> str(s.xpRules().levelStep())),
			new Field("monster.first_threshold", Tab.MONSTER, 0, s -> str(s.monsterRules().firstThreshold())),
			new Field("monster.threshold_growth", Tab.MONSTER, 0, s -> str(s.monsterRules().thresholdGrowth())),
			new Field("monster.min_interval_minutes", Tab.MONSTER, 0, s -> str(s.monsterRules().minIntervalTicks() / 1200)),
			new Field("monster.floor_minutes", Tab.MONSTER, 0, s -> str(s.monsterRules().floorTicks() / 1200)),
			new Field("monster.xp_per_round", Tab.MONSTER, 1, s -> str(s.monsterRules().xpPerRound())),
			new Field("monster.elite_chance_percent", Tab.MONSTER, 1, s -> str(Math.round(s.monsterRules().eliteChance() * 100))),
			new Field("monster.elite_max", Tab.MONSTER, 1, s -> str(s.monsterRules().eliteMax())),
			new Field("br.lives", Tab.BATTLE_ROYALE, 0, s -> str(s.battleRoyale().lives())),
			new Field("br.border_start", Tab.BATTLE_ROYALE, 0, s -> str(s.battleRoyale().borderStart())),
			new Field("br.border_end", Tab.BATTLE_ROYALE, 0, s -> str(s.battleRoyale().borderEnd())),
			new Field("br.phases", Tab.BATTLE_ROYALE, 0, s -> str(s.battleRoyale().phases())),
			new Field("br.wait_seconds", Tab.BATTLE_ROYALE, 0, s -> str(s.battleRoyale().waitSeconds())),
			new Field("br.shrink_seconds", Tab.BATTLE_ROYALE, 0, s -> str(s.battleRoyale().shrinkSeconds())),
			new Field("br.peace_seconds", Tab.BATTLE_ROYALE, 1, s -> str(s.battleRoyale().peaceSeconds())),
			new Field("br.damage_per_block", Tab.BATTLE_ROYALE, 1,
					s -> String.format(Locale.ROOT, "%.2f", s.battleRoyale().damagePerBlock())),
			new Field("br.kill_xp", Tab.BATTLE_ROYALE, 1, s -> str(s.battleRoyale().killXp())),
			new Field("br.phase_xp", Tab.BATTLE_ROYALE, 1, s -> str(s.battleRoyale().phaseXp())),
			new Field("br.respawn_invuln_seconds", Tab.BATTLE_ROYALE, 1,
					s -> str(s.battleRoyale().respawnInvulnSeconds())),
		new Field("br.respawn_delay_seconds", Tab.BR_RULES, 0, s -> str(s.battleRoyale().options().respawnDelaySeconds())),
		new Field("br.team_size", Tab.BR_RULES, 0, s -> str(s.battleRoyale().options().teamSize())),
		new Field("br.disconnect_seconds", Tab.BR_RULES, 0, s -> str(s.battleRoyale().options().disconnectSeconds())),
		new Field("br.frag.kill", Tab.BR_RULES, 0, s -> str(s.battleRoyale().fragments().kill())),
		new Field("br.frag.steal_percent", Tab.BR_RULES, 0, s -> str(s.battleRoyale().fragments().stealPercent())),
		new Field("br.frag.assist", Tab.BR_RULES, 0, s -> str(s.battleRoyale().fragments().assist())),
		new Field("br.frag.interval_seconds", Tab.BR_RULES, 1, s -> str(s.battleRoyale().fragments().intervalSeconds())),
		new Field("br.frag.interval_amount", Tab.BR_RULES, 1, s -> str(s.battleRoyale().fragments().intervalAmount())),
		new Field("br.frag.supply", Tab.BR_RULES, 1, s -> str(s.battleRoyale().fragments().supply())),
		new Field("br.frag.phase", Tab.BR_RULES, 1, s -> str(s.battleRoyale().fragments().phase())),
		new Field("br.frag.chest_percent", Tab.BR_RULES, 1, s -> str(s.battleRoyale().fragments().chestPercent())),
		new Field("br.frag.mob_percent", Tab.BR_RULES, 1, s -> str(s.battleRoyale().fragments().mobPercent())));

	private AdminStatePayload state;
	private Tab tab = Tab.GAME;
	/** 사용자가 고친 입력값(필드 키 → 문자열). 적용 후 서버 값으로 다시 채운다. */
	private final Map<String, String> drafts = new HashMap<>();
	private boolean monsterEnabledDraft;
	private boolean blockDimensionsDraft;
	private com.mayhem.game.RosterVisibility rosterVisibilityDraft = com.mayhem.game.RosterVisibility.NAMES;
	private boolean randomSpawnDraft;
	private boolean useCenterDraft;
	private boolean finalGlowDraft;
	private boolean killTokenDraft;
	private Component message = Component.empty();
	private int messageColor = 0xFFFFFFFF;
	private EditBox presetBox;
	/** G4: 플레이어 탭에서 고른 증강·후보 등급(화면 재구성 사이 유지) */
	private net.minecraft.resources.@org.jspecify.annotations.Nullable Identifier selectedAugment;
	private int offerTier = com.mayhem.augment.AugmentTier.DIAMOND.ordinal();
	private String presetName = "";
	private int presetIndex;
	private ClearCondition.Type newType = ClearCondition.Type.KILL_ENTITY;
	private String newTarget = "minecraft:ender_dragon";
	private String newCount = "1";
	private EditBox amountBox;

	public AdminScreen(AdminStatePayload state) {
		super(Component.translatable("mayhem.admin.title"));
		resetDrafts(state);
	}

	private static String str(long value) {
		return Long.toString(value);
	}

	private void resetDrafts(AdminStatePayload state) {
		this.state = state;
		drafts.clear();
		FIELDS.forEach(f -> drafts.put(f.key(), f.read().apply(state.settings())));
		monsterEnabledDraft = state.settings().monsterRules().enabled();
		blockDimensionsDraft = state.settings().battleRoyale().blockDimensions();
		rosterVisibilityDraft = state.settings().battleRoyale().rosterVisibility();
		randomSpawnDraft = state.settings().battleRoyale().options().randomSpawn();
		useCenterDraft = state.settings().battleRoyale().options().useCenter();
		finalGlowDraft = state.settings().battleRoyale().options().finalGlow();
		killTokenDraft = state.settings().battleRoyale().fragments().killToken();
	}

	/** 서버가 새 상태를 보냈을 때. 적용 직후라면 입력값도 서버 값으로 맞춘다. */
	public void update(AdminStatePayload newState) {
		resetDrafts(newState);
		rebuildWidgets();
	}

	public Tab tab() {
		return tab;
	}

	@Override
	protected void init() {
		int tabWidth = Math.min(90, (width - 20) / Tab.values().length);
		int x = (width - tabWidth * Tab.values().length) / 2;
		for (Tab t : Tab.values()) {
			Button button = MayhemButton.builder(t.label(), b -> {
				tab = t;
				startEffectList = false;
				message = Component.empty();
				rebuildWidgets();
			}).bounds(x, 24, tabWidth - 2, 20).style(MayhemButton.Style.TAB).selected(t == tab).build();
			addRenderableWidget(button);
			x += tabWidth;
		}
		switch (tab) {
			case GAME -> initGame();
			case SETTINGS -> initSettings();
			case CLEAR -> initClear();
			case AUGMENT, MONSTER, BATTLE_ROYALE, BR_RULES -> initNumbers();
			case PLAYERS -> initPlayers();
		}
	}

	private int left() {
		return width / 2 - 150;
	}

	/** 진행 탭: 시작·대기실 복귀, 위협도, 디버그. 게임 규칙 설정은 게임 설정 탭({@link #initSettings}). */
	private void initGame() {
		int y = 84;
		boolean lobby = state.phase() == GamePhase.LOBBY;
		Button start = MayhemButton.builder(Component.translatable("mayhem.admin.game.start"),
				b -> send(Action.START, 0, "")).bounds(left(), y, 148, 20).style(MayhemButton.Style.PRIMARY)
				.accent(MayhemUi.SUCCESS).build();
		start.active = lobby;
		addRenderableWidget(start);
		Button reset = MayhemButton.builder(Component.translatable("mayhem.admin.game.reset"),
				b -> send(Action.RESET, 0, "")).bounds(left() + 152, y, 148, 20).style(MayhemButton.Style.DANGER).build();
		reset.active = !lobby;
		addRenderableWidget(reset);

		// 몬스터 진영: 즉시 1라운드 뽑기 / 초기화(진행 중 야생에서만 의미 있음)
		boolean wildRunning = !state.battleRoyale() && state.phase() != GamePhase.LOBBY;
		Button monsterDraft = MayhemButton.builder(Component.translatable("mayhem.admin.monster.draft"),
				b -> send(Action.MONSTER_DRAFT, 0, "")).bounds(left(), y + 28, 148, 20).build();
		monsterDraft.active = wildRunning;
		addRenderableWidget(monsterDraft);
		Button monsterReset = MayhemButton.builder(Component.translatable("mayhem.admin.monster.reset"),
				b -> send(Action.MONSTER_RESET, 0, "")).bounds(left() + 152, y + 28, 148, 20)
				.style(MayhemButton.Style.DANGER).build();
		monsterReset.active = wildRunning;
		addRenderableWidget(monsterReset);

		// G4 디버그: 배틀로얄 진행 건너뛰기(진행 중 배틀로얄에서만), 전원 스킬 쿨다운 초기화
		boolean brRunning = state.battleRoyale() && state.phase() == GamePhase.RUNNING;
		Button nextShrink = MayhemButton.builder(Component.translatable("mayhem.admin.debug.next_shrink"),
				b -> send(Action.BR_NEXT_SHRINK, 0, "")).bounds(left(), y + 56, 98, 20).build();
		nextShrink.active = brRunning;
		addRenderableWidget(nextShrink);
		Button endPeace = MayhemButton.builder(Component.translatable("mayhem.admin.debug.end_peace"),
				b -> send(Action.BR_END_PEACE, 0, "")).bounds(left() + 101, y + 56, 98, 20).build();
		endPeace.active = brRunning;
		addRenderableWidget(endPeace);
		addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.debug.reset_cooldowns"),
				b -> send(Action.RESET_COOLDOWNS, 0, "")).bounds(left() + 202, y + 56, 98, 20).build());
	}

	/** 게임 설정 탭: 모드(배틀로얄 on/off), 프리셋, 시작 효과. 바꾸는 것은 대기실에서만. */
	private void initSettings() {
		boolean lobby = state.phase() == GamePhase.LOBBY;
		if (startEffectList) {
			initStartEffectList(lobby);
			return;
		}
		int y = 70;
		Button mode = MayhemButton.builder(Component.translatable("mayhem.admin.game.battle_royale",
						Component.translatable(state.battleRoyale() ? "options.on" : "options.off")),
				b -> send(Action.SET_BATTLE_ROYALE, state.battleRoyale() ? 0 : 1, "")).bounds(left(), y, 300, 20).build();
		mode.active = lobby;
		addRenderableWidget(mode);

		// 시작 효과: [켜기/끄기][효과 목록(켜진 수)]. 켜져 있으면 목록에서 켠 효과 중 하나가 무작위로 걸린다
		var view = state.startEffects();
		boolean on = view.mode() != com.mayhem.game.StartEffects.Mode.OFF.ordinal();
		Button effectMode = MayhemButton.builder(Component.translatable("mayhem.admin.start_effect.mode",
						Component.translatable(on ? "options.on" : "options.off")),
				b -> send(Action.START_EFFECT_MODE, on ? com.mayhem.game.StartEffects.Mode.OFF.ordinal()
						: com.mayhem.game.StartEffects.Mode.RANDOM.ordinal(), "")).bounds(left(), y + 24, 148, 20).build();
		effectMode.active = lobby;
		addRenderableWidget(effectMode);
		int total = com.mayhem.game.StartEffects.Effect.values().length;
		long enabled = java.util.Arrays.stream(com.mayhem.game.StartEffects.Effect.values())
				.filter(e -> !view.excluded().contains(e.id())).count();
		addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.start_effect.list", enabled, total), b -> {
			startEffectList = true;
			rebuildWidgets();
		}).bounds(left() + 152, y + 24, 148, 20).build());
		// 시작 효과 동시 개수(1 → 2 → 3 → 1)
		int count = view.count();
		Button countButton = MayhemButton.builder(Component.translatable("mayhem.admin.start_effect.count", count),
				b -> send(Action.START_EFFECT_COUNT, count % com.mayhem.game.StartEffects.MAX_COUNT + 1, ""))
				.bounds(left(), y + 48, 148, 20).build();
		countButton.active = lobby;
		addRenderableWidget(countButton);
		boolean minimap = state.match().minimap();
		addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.minimap", onOff(minimap)),
				b -> send(Action.SET_MINIMAP, minimap ? 0 : 1, "")).bounds(left() + 152, y + 48, 148, 20).build());
		y += 24;

		// G3 프리셋: [저장된 프리셋 순환][불러오기] [새 이름][저장]. 불러오기는 대기실에서만
		List<String> presets = state.presets();
		presetIndex = presets.isEmpty() ? 0 : Math.floorMod(presetIndex, presets.size());
		Component selectedPreset = presets.isEmpty() ? Component.translatable("mayhem.admin.preset.none")
				: presetLabel(presets.get(presetIndex));
		Button cycle = MayhemButton.builder(Component.translatable("mayhem.admin.preset.selected", selectedPreset), b -> {
			presetIndex++;
			rebuildWidgets();
		}).bounds(left(), y + 60, 108, 20).build();
		cycle.active = presets.size() > 1;
		cycle.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
				Component.translatable("mayhem.admin.preset.tooltip")));
		addRenderableWidget(cycle);
		Button load = MayhemButton.builder(Component.translatable("mayhem.admin.preset.load"),
				b -> send(Action.LOAD_PRESET, 0, presets.get(presetIndex))).bounds(left() + 112, y + 60, 54, 20).build();
		load.active = lobby && !presets.isEmpty();
		addRenderableWidget(load);
		presetBox = new EditBox(font, left() + 170, y + 60, 74, 20, Component.translatable("mayhem.admin.preset.name"));
		presetBox.setMaxLength(32);
		// 26.4 EditBox에는 입력 필터가 없다. 이름 규칙은 서버(Presets.validName)가 검사하고 실패 메시지를 보낸다.
		presetBox.setHint(Component.translatable("mayhem.admin.preset.name"));
		presetBox.setValue(presetName);
		presetBox.setResponder(text -> presetName = text);
		addRenderableWidget(presetBox);
		addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.preset.save"), b -> {
			if (presetName.isEmpty()) {
				error("mayhem.admin.preset.name_required");
			} else {
				send(Action.SAVE_PRESET, 0, presetName);
			}
		}).bounds(left() + 248, y + 60, 52, 20).build());
	}

	/** 시작 효과 목록: 효과마다 버튼 하나, 누르면 켜기/끄기(무작위 후보에 넣고 빼기). 2열. */
	private void initStartEffectList(boolean lobby) {
		var view = state.startEffects();
		com.mayhem.game.StartEffects.Effect[] effects = com.mayhem.game.StartEffects.Effect.values();
		int rows = (effects.length + 1) / 2;
		for (int i = 0; i < effects.length; i++) {
			com.mayhem.game.StartEffects.Effect effect = effects[i];
			boolean enabled = !view.excluded().contains(effect.id());
			Component label = Component.literal(enabled ? "✔ " : "✘ ")
					.append(Component.translatable(com.mayhem.game.StartEffects.nameKey(effect)))
					.withStyle(enabled ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.DARK_GRAY);
			Button button = MayhemButton.builder(label, b -> send(Action.START_EFFECT_EXCLUDE, 0, effect.id()))
					.bounds(left() + (i / rows) * 152, 70 + (i % rows) * 22, 148, 20).build();
			button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
					Component.translatable(com.mayhem.game.StartEffects.descKey(effect))));
			button.active = lobby;
			addRenderableWidget(button);
		}
		addRenderableWidget(MayhemButton.builder(Component.translatable("gui.back"), b -> {
			startEffectList = false;
			rebuildWidgets();
		}).bounds(effects.length % 2 == 1 ? left() + 152 : left() + 76, 70 + (effects.length % 2 == 1 ? rows - 1 : rows) * 22,
				148, 20).build());
	}

	private boolean startEffectList;

	private int columnX(int column) {
		return width / 2 - 205 + column * 210;
	}

	/** 현재 탭 입력 칸의 최대 행 수. */
	private int numberRows() {
		int[] rows = new int[2];
		FIELDS.stream().filter(f -> f.tab() == tab).forEach(f -> rows[f.column()]++);
		return Math.max(rows[0], rows[1]);
	}

	private void initNumbers() {
		int[] rows = new int[2];
		for (Field field : FIELDS) {
			if (field.tab() != tab) {
				continue;
			}
			EditBox box = new EditBox(font, columnX(field.column()) + 140, TOP + rows[field.column()]++ * ROW, 60, 18,
					Component.translatable("mayhem.admin.field." + field.key()));
			box.setMaxLength(8);
			box.setValue(drafts.get(field.key()));
			box.setResponder(value -> drafts.put(field.key(), value));
			addRenderableWidget(box);
		}
		int y = TOP + numberRows() * ROW;
		if (tab == Tab.MONSTER) {
			addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.field.monster.enabled",
							Component.translatable(monsterEnabledDraft ? "options.on" : "options.off")), b -> {
				monsterEnabledDraft = !monsterEnabledDraft;
				rebuildWidgets();
			}).bounds(left(), y + 4, 300, 20).build());
			y += 28;
		}
		if (tab == Tab.BR_RULES) {
			initBrRules(y);
			return;
		}
		if (tab == Tab.BATTLE_ROYALE) {
			// 화면 높이가 낮아 토글·적용·되돌리기를 한 줄에 둔다
			Button toggle = MayhemButton.builder(Component.translatable("mayhem.admin.field.br.block_dimensions",
					onOff(blockDimensionsDraft)), b -> {
				blockDimensionsDraft = !blockDimensionsDraft;
				rebuildWidgets();
			}).bounds(left(), y + 4, 90, 20).build();
			addRenderableWidget(toggle);
			// A12: 진행 중 다른 플레이어 증강 공개 범위(전체 → 이름만 → 비공개 순환)
			Button visibility = MayhemButton.builder(Component.translatable("mayhem.admin.field.br.roster_visibility",
					Component.translatable("mayhem.roster_visibility." + rosterVisibilityDraft.getSerializedName())), b -> {
				rosterVisibilityDraft = rosterVisibilityDraft.next();
				rebuildWidgets();
			}).bounds(left() + 94, y + 4, 90, 20).build();
			visibility.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
					Component.translatable("mayhem.admin.field.br.roster_visibility.tooltip")));
			addRenderableWidget(visibility);
			addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.apply"), b -> apply()).style(MayhemButton.Style.PRIMARY)
					.bounds(left() + 188, y + 4, 54, 20).build());
			addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.revert"), b -> {
				resetDrafts(state);
				rebuildWidgets();
			}).bounds(left() + 246, y + 4, 54, 20).build());
			return;
		}
		addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.apply"), b -> apply()).style(MayhemButton.Style.PRIMARY)
				.bounds(left(), y + 8, 148, 20).build());
		addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.revert"), b -> {
			resetDrafts(state);
			rebuildWidgets();
		}).bounds(left() + 152, y + 8, 148, 20).build());
	}

	/** 배틀로얄 규칙 탭 아래쪽: 켜기/끄기 4개, 중앙·기본템 버튼, 적용·되돌리기. */
	private void initBrRules(int y) {
		boolean lobby = state.phase() == GamePhase.LOBBY;
		String[] keys = {"random_spawn", "use_center", "final_glow", "kill_token"};
		boolean[] values = {randomSpawnDraft, useCenterDraft, finalGlowDraft, killTokenDraft};
		for (int i = 0; i < keys.length; i++) {
			int index = i;
			addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.field.br." + keys[i], onOff(values[i])), b -> {
				switch (index) {
					case 0 -> randomSpawnDraft = !randomSpawnDraft;
					case 1 -> useCenterDraft = !useCenterDraft;
					case 2 -> finalGlowDraft = !finalGlowDraft;
					default -> killTokenDraft = !killTokenDraft;
				}
				rebuildWidgets();
			}).bounds(left() + i * 76, y + 4, 72, 20).build());
		}
		Button center = MayhemButton.builder(Component.translatable("mayhem.admin.br.set_center"),
				b -> send(Action.BR_SET_CENTER, 0, "")).bounds(left(), y + 28, 98, 20).build();
		center.active = lobby;
		addRenderableWidget(center);
		Button saveKit = MayhemButton.builder(Component.translatable("mayhem.admin.br.kit_save"),
				b -> send(Action.BR_KIT, 1, "")).bounds(left() + 101, y + 28, 98, 20).build();
		saveKit.active = lobby;
		saveKit.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
				Component.translatable("mayhem.admin.br.kit_save.tooltip")));
		addRenderableWidget(saveKit);
		Button clearKit = MayhemButton.builder(Component.translatable("mayhem.admin.br.kit_clear"),
				b -> send(Action.BR_KIT, 0, "")).bounds(left() + 202, y + 28, 98, 20).style(MayhemButton.Style.DANGER).build();
		clearKit.active = lobby;
		addRenderableWidget(clearKit);
		addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.apply"), b -> apply())
				.style(MayhemButton.Style.PRIMARY).bounds(left(), y + 52, 148, 20).build());
		addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.revert"), b -> {
			resetDrafts(state);
			rebuildWidgets();
		}).bounds(left() + 152, y + 52, 148, 20).build());
	}

	/** 내장 프리셋(@이름)은 번역된 이름으로 보인다. */
	private static Component presetLabel(String name) {
		return com.mayhem.game.Presets.builtIn(name)
				? Component.translatable("mayhem.preset.builtin." + name.substring(1)) : Component.literal(name);
	}

	private void initClear() {
		ClearSettings clear = state.clear();
		boolean lobby = state.phase() == GamePhase.LOBBY;
		Button mode = MayhemButton.builder(Component.translatable(clear.mode().translationKey()), b -> sendClear(
				new ClearSettings(clear.mode() == ClearSettings.Mode.COOP ? ClearSettings.Mode.SOLO : ClearSettings.Mode.COOP,
						clear.endOnFirstWinner(), clear.pvp(), clear.conditions()))).bounds(left(), 50, 98, 20).build();
		Button endFirst = MayhemButton.builder(Component.translatable("mayhem.admin.clear.end_on_first",
				onOff(clear.endOnFirstWinner())), b -> sendClear(new ClearSettings(clear.mode(), !clear.endOnFirstWinner(),
				clear.pvp(), clear.conditions()))).bounds(left() + 101, 50, 98, 20).build();
		Button pvp = MayhemButton.builder(Component.translatable("mayhem.admin.clear.pvp", onOff(clear.pvp())),
				b -> sendClear(new ClearSettings(clear.mode(), clear.endOnFirstWinner(), !clear.pvp(), clear.conditions())))
				.bounds(left() + 202, 50, 98, 20).build();
		mode.active = lobby;
		endFirst.active = lobby && clear.mode() == ClearSettings.Mode.SOLO;
		pvp.active = lobby;
		addRenderableWidget(mode);
		addRenderableWidget(endFirst);
		addRenderableWidget(pvp);

		int y = 92;
		for (int i = 0; i < clear.conditions().size(); i++) {
			int index = i;
			Button remove = MayhemButton.builder(Component.literal("X"), b -> {
				List<ClearCondition> list = new ArrayList<>(clear.conditions());
				list.remove(index);
				sendClear(new ClearSettings(clear.mode(), clear.endOnFirstWinner(), clear.pvp(), list));
			}).bounds(left() + 280, y - 4, 20, 16).build();
			remove.active = lobby;
			addRenderableWidget(remove);
			y += 18;
		}

		int addY = height - 52;
		Button type = MayhemButton.builder(typeLabel(newType), b -> {
			newType = ClearCondition.Type.values()[(newType.ordinal() + 1) % ClearCondition.Type.values().length];
			newTarget = switch (newType) {
				case KILL_ENTITY -> "minecraft:ender_dragon";
				case COLLECT_ITEM -> "minecraft:diamond";
				case ADVANCEMENT -> "minecraft:story/enter_the_nether";
				case AUGMENT_LEVEL -> "";
			};
			rebuildWidgets();
		}).bounds(left(), addY, 96, 20).build();
		EditBox target = new EditBox(font, left() + 100, addY, 116, 20, Component.translatable("mayhem.admin.clear.target"));
		target.setMaxLength(128);
		target.setValue(newTarget);
		target.setResponder(v -> newTarget = v);
		target.active = newType.usesTarget();
		target.setEditable(newType.usesTarget());
		EditBox count = new EditBox(font, left() + 220, addY, 40, 20, Component.translatable("mayhem.admin.clear.count"));
		count.setMaxLength(5);
		count.setValue(newType == ClearCondition.Type.ADVANCEMENT ? "1" : newCount);
		count.setResponder(v -> newCount = v);
		count.setEditable(newType != ClearCondition.Type.ADVANCEMENT);
		Button add = MayhemButton.builder(Component.literal("+"), b -> addCondition()).bounds(left() + 264, addY, 36, 20).build();
		for (var widget : List.of(type, add)) {
			widget.active = lobby && clear.conditions().size() < ClearSettings.MAX_CONDITIONS;
		}
		addRenderableWidget(type);
		addRenderableWidget(target);
		addRenderableWidget(count);
		addRenderableWidget(add);
	}

	private void addCondition() {
		Optional<Integer> count = newType == ClearCondition.Type.ADVANCEMENT ? Optional.of(1)
				: parseInt(newCount, 1, ClearCondition.MAX_COUNT);
		Identifier target = newType.usesTarget() ? Identifier.tryParse(newTarget.trim())
				: Identifier.withDefaultNamespace("air");
		if (count.isEmpty() || target == null) {
			error("mayhem.admin.error.number");
			return;
		}
		ClearCondition condition = new ClearCondition(newType, target, count.get());
		// 엔티티·아이템은 클라이언트에서도 존재 확인. 발전과제는 서버가 판단한다.
		boolean known = switch (newType) {
			case KILL_ENTITY -> BuiltInRegistries.ENTITY_TYPE.containsKey(target);
			case COLLECT_ITEM -> BuiltInRegistries.ITEM.containsKey(target) && !target.getPath().equals("air");
			case ADVANCEMENT, AUGMENT_LEVEL -> true;
		};
		if (!known) {
			error("mayhem.admin.error.unknown_target");
			return;
		}
		ClearSettings clear = state.clear();
		List<ClearCondition> list = new ArrayList<>(clear.conditions());
		list.add(condition);
		sendClear(new ClearSettings(clear.mode(), clear.endOnFirstWinner(), clear.pvp(), list));
	}

	private void sendClear(ClearSettings clear) {
		message = Component.empty();
		ClientPlayNetworking.send(new AdminActionPayload(Action.SET_CLEAR, 0, "", Optional.empty(), Optional.of(clear)));
	}

	private static Component onOff(boolean value) {
		return Component.translatable(value ? "options.on" : "options.off");
	}

	private static Component typeLabel(ClearCondition.Type type) {
		return Component.translatable("mayhem.admin.clear.type." + type.getSerializedName());
	}

	/** 메뉴 목록용 설명(클라이언트에서 만든다. 발전과제는 id로 표시). */
	private static Component describe(ClearCondition condition) {
		Component name = switch (condition.type()) {
			case KILL_ENTITY -> BuiltInRegistries.ENTITY_TYPE.getOptional(condition.target())
					.map(t -> t.getDescription()).orElse(Component.literal(condition.target().toString()));
			case COLLECT_ITEM -> BuiltInRegistries.ITEM.getOptional(condition.target())
					.map(item -> (Component) Component.translatable(item.getDescriptionId()))
					.orElse(Component.literal(condition.target().toString()));
			case ADVANCEMENT -> Component.literal(condition.target().toString());
			case AUGMENT_LEVEL -> Component.empty();
		};
		return Component.translatable("mayhem.clear.condition." + condition.type().getSerializedName(), name)
				.append(condition.goal() > 1 ? " ×" + condition.goal() : "");
	}

	private void initPlayers() {
		amountBox = new EditBox(font, left() + 200, 56, 100, 18, Component.translatable("mayhem.admin.players.amount"));
		amountBox.setMaxLength(6);
		amountBox.setValue("1");
		addRenderableWidget(amountBox);

		// G4 디버그: 지급·제거할 증강 선택(선택기: 검색·시너지 카테고리), 강제 후보 등급 순환
		List<com.mayhem.network.AdminStatePayload.AugmentEntry> augments = state.augments();
		if (selectedAugment == null || augments.stream().noneMatch(e -> e.id().equals(selectedAugment))) {
			selectedAugment = augments.isEmpty() ? null : augments.getFirst().id();
		}
		Component augmentLabel = selectedAugment == null ? Component.translatable("mayhem.admin.preset.none")
				: augmentName(selectedAugment);
		Button selected = MayhemButton.builder(augmentLabel, b -> minecraft.gui.setScreen(
				new AugmentPickerScreen(this, augments, selectedAugment, id -> selectedAugment = id)))
				.bounds(left() + 40, 78, 176, 18).build();
		if (selectedAugment != null) {
			net.minecraft.resources.Identifier id = selectedAugment;
			selected.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(id.toString() + "\n")
					.append(com.mayhem.client.AugmentText.description(id, com.mayhem.client.ClientAugmentState.battleRoyale()))));
		}
		selected.active = !augments.isEmpty();
		addRenderableWidget(selected);
		com.mayhem.augment.AugmentTier tier = com.mayhem.augment.AugmentTier.values()[offerTier];
		addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.debug.offer_tier",
				Component.translatable(tier.translationKey())), b -> {
			// 에메랄드(히든)는 강제 제시 대상이 아니다
			offerTier = (offerTier + 1) % com.mayhem.augment.AugmentTier.EMERALD.ordinal();
			rebuildWidgets();
		}).bounds(left() + 220, 78, 80, 18).build());

		int y = 104;
		for (String name : playerRows()) {
			addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.players.tokens"),
					b -> sendAmount(Action.GIVE_TOKENS, name)).bounds(left() + 70, y, 40, 18).build());
			addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.players.xp"),
					b -> sendAmount(Action.GIVE_XP, name)).bounds(left() + 112, y, 34, 18).build());
			addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.players.fragments"),
					b -> sendAmount(Action.GIVE_FRAGMENTS, name)).bounds(left() + 148, y, 38, 18).build());
			Button give = MayhemButton.builder(Component.literal("+A"), b -> sendAugment(Action.GIVE_AUGMENT, name))
					.bounds(left() + 188, y, 28, 18).build();
			give.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("mayhem.admin.debug.give_augment")));
			give.active = !augments.isEmpty();
			addRenderableWidget(give);
			Button remove = MayhemButton.builder(Component.literal("-A"), b -> sendAugment(Action.REMOVE_AUGMENT, name))
					.bounds(left() + 218, y, 28, 18).build();
			remove.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("mayhem.admin.debug.remove_augment")));
			remove.active = !augments.isEmpty();
			addRenderableWidget(remove);
			Button offer = MayhemButton.builder(Component.translatable("mayhem.admin.debug.offer"),
					b -> send(Action.FORCE_OFFER, offerTier, name)).bounds(left() + 248, y, 34, 18).build();
			offer.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("mayhem.admin.debug.offer.tooltip")));
			addRenderableWidget(offer);
			addRenderableWidget(MayhemButton.builder(Component.translatable("mayhem.admin.players.clear"),
					b -> send(Action.CLEAR_PLAYER, 0, name)).bounds(left() + 284, y, 40, 18).style(MayhemButton.Style.DANGER).build());
			y += 22;
		}
	}

	/** 플레이어 탭 맨 위 "전체" 줄: 누르면 목록의 모든 플레이어에게 같은 요청을 보낸다(2026-12-14). */
	private static final String ALL_PLAYERS = "*"; // 플레이어 이름에 쓸 수 없는 문자

	private List<String> playerRows() {
		List<String> rows = new java.util.ArrayList<>();
		if (!state.players().isEmpty()) {
			rows.add(ALL_PLAYERS);
		}
		rows.addAll(state.players());
		return rows;
	}

	private List<String> targets(String player) {
		return player.equals(ALL_PLAYERS) ? state.players() : List.of(player);
	}

	private static Component augmentName(net.minecraft.resources.Identifier id) {
		return Component.translatable("augment." + id.getNamespace() + "." + id.getPath());
	}

	private void sendAugment(Action action, String player) {
		net.minecraft.resources.Identifier augment = selectedAugment;
		if (augment == null) {
			return;
		}
		parseInt(amountBox.getValue(), 1, 99).ifPresentOrElse(v -> {
			message = Component.empty();
			for (String name : targets(player)) {
				ClientPlayNetworking.send(new AdminActionPayload(action, v, name, Optional.empty(), Optional.empty(),
						Optional.of(augment)));
			}
		}, () -> error("mayhem.admin.error.number"));
	}

	private void sendAmount(Action action, String player) {
		parseInt(amountBox.getValue(), 1, 100_000).ifPresentOrElse(v -> send(action, v, player),
				() -> error("mayhem.admin.error.number"));
	}

	/** 화면에 없는 정예·단련 수치는 서버 값을 그대로 둔다. */
	private MonsterRules monsterRules() {
		MonsterRules base = state.settings().monsterRules();
		return new MonsterRules(monsterEnabledDraft, num("monster.first_threshold"), num("monster.threshold_growth"),
				num("monster.min_interval_minutes") * 1200, num("monster.floor_minutes") * 1200, num("monster.xp_per_round"),
				base.forgeHealth(), base.forgeDamage(), base.eliteGraceTicks(), num("monster.elite_chance_percent") / 100F,
				num("monster.elite_max"), base.eliteLifetimeTicks(), base.eliteHealthMultiplier(), base.eliteFragments());
	}

	private void apply() {
		try {
			AdminSettings settings = new AdminSettings(
					new TierWeights(num("tier.iron"), num("tier.gold"), num("tier.diamond")),
					new XpRules(num("xp.hostile_kill"), num("xp.ore_mined"), num("xp.advancement"),
							num("xp.level_base"), num("xp.level_step"), num("xp.chest_opened"),
							num("xp.passive_kill"), num("xp.advancement_challenge"), num("xp.start_tokens"),
							num("xp.multiplier_percent")),
					monsterRules(),
					new BattleRoyaleSettings(num("br.lives"), num("br.border_start"), num("br.border_end"),
							num("br.phases"), num("br.wait_seconds"), num("br.shrink_seconds"), num("br.peace_seconds"),
							Float.parseFloat(drafts.get("br.damage_per_block").trim()), num("br.kill_xp"),
							num("br.phase_xp"), num("br.respawn_invuln_seconds"), blockDimensionsDraft,
							rosterVisibilityDraft, brOptions(), brFragments()),
					new FragmentRules(num("fragment.iron"), num("fragment.gold"), num("fragment.diamond")));
			if (settings.battleRoyale().borderEnd() >= settings.battleRoyale().borderStart()) {
				error("mayhem.admin.error.br_border");
				return;
			}
			// 서버와 같은 범위 검사를 먼저 해서 잘못된 값은 보내지 않는다(서버도 다시 검사).
			if (!settings.isValid()) {
				error("mayhem.admin.error.range");
				return;
			}
			ClientPlayNetworking.send(new AdminActionPayload(Action.APPLY_SETTINGS, 0, "", Optional.of(settings), Optional.empty()));
			message = Component.translatable("mayhem.admin.applied");
			messageColor = 0xFF8FD18F;
		} catch (NumberFormatException e) {
			error("mayhem.admin.error.number");
		}
	}

	private com.mayhem.game.BrOptions brOptions() {
		com.mayhem.game.BrOptions base = state.settings().battleRoyale().options();
		return new com.mayhem.game.BrOptions(num("br.respawn_delay_seconds"), randomSpawnDraft, useCenterDraft,
				base.centerSet(), base.centerX(), base.centerZ(), num("br.team_size"), num("br.disconnect_seconds"),
				finalGlowDraft);
	}

	private com.mayhem.game.BrFragments brFragments() {
		return new com.mayhem.game.BrFragments(num("br.frag.kill"), num("br.frag.steal_percent"), killTokenDraft,
				num("br.frag.assist"), num("br.frag.interval_seconds"), num("br.frag.interval_amount"), num("br.frag.supply"),
				num("br.frag.phase"), num("br.frag.chest_percent"), num("br.frag.mob_percent"));
	}

	private int num(String key) {
		return Integer.parseInt(drafts.get(key).trim());
	}

	private static Optional<Integer> parseInt(String value, int min, int max) {
		try {
			int v = Integer.parseInt(value.trim());
			return v >= min && v <= max ? Optional.of(v) : Optional.empty();
		} catch (NumberFormatException e) {
			return Optional.empty();
		}
	}

	private void error(String key) {
		message = Component.translatable(key);
		messageColor = 0xFFFF6060;
	}

	private void send(Action action, int value, String target) {
		message = Component.empty();
		for (String name : targets(target)) {
			ClientPlayNetworking.send(new AdminActionPayload(action, value, name, Optional.empty(), Optional.empty()));
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		// 탭 아래 내용 영역 패널
		int panelLeft = Math.max(4, width / 2 - 218);
		MayhemUi.panel(graphics, panelLeft, 46, width - panelLeft * 2, height - 46 - 28, MayhemUi.PANEL_SOFT);
		graphics.fill(panelLeft, 46, width - panelLeft, 47, MayhemUi.GOLD);
		graphics.centeredText(font, title, width / 2, 9, MayhemUi.GOLD);
		switch (tab) {
			case GAME -> {
				graphics.text(font, Component.translatable("mayhem.admin.game.phase",
						Component.translatable(state.phase().translationKey())), left(), 56, 0xFFFFFFFF);
				graphics.text(font, Component.translatable("mayhem.admin.game.elapsed", state.elapsedTicks() / 1200,
						state.rounds()), left(), 70, 0xFFBFC3CC);
			}
			case SETTINGS -> {
				if (startEffectList) {
					graphics.text(font, Component.translatable("mayhem.admin.start_effect.list_title"), left(), 56, 0xFFFFCC33);
				} else {
					if (state.phase() != GamePhase.LOBBY) {
						graphics.text(font, Component.translatable("mayhem.admin.settings.locked"), left(), 56, 0xFFFFCC33);
					}
					graphics.text(font, Component.translatable("mayhem.admin.settings.preset"), left(), 144, 0xFFBFC3CC);
				}
			}
			case AUGMENT, MONSTER, BATTLE_ROYALE, BR_RULES -> {
				if (tab == Tab.BR_RULES) {
					var options = state.settings().battleRoyale().options();
					Component center = options.centerSet()
							? Component.translatable("mayhem.admin.br.center", options.centerX(), options.centerZ())
							: Component.translatable("mayhem.admin.br.center_none");
					graphics.text(font, Component.translatable("mayhem.admin.br.status", center, state.match().kitSize()),
							left(), height - 46, 0xFFBFC3CC);
				}
				if ((tab == Tab.BATTLE_ROYALE || tab == Tab.BR_RULES) && state.phase() != GamePhase.LOBBY) {
					graphics.centeredText(font, Component.translatable("mayhem.admin.br.locked"), width / 2, 46, 0xFFFFCC33);
				}
				int[] rows = new int[2];
				for (Field field : FIELDS) {
					if (field.tab() == tab) {
						graphics.text(font, Component.translatable("mayhem.admin.field." + field.key()),
								columnX(field.column()), TOP + 5 + rows[field.column()]++ * ROW, 0xFFFFFFFF);
					}
				}
			}
			case CLEAR -> {
				int y = 78;
				graphics.text(font, Component.translatable(state.phase() == GamePhase.LOBBY
						? "mayhem.admin.clear.list" : "mayhem.admin.clear.locked"), left(), y, 0xFFFFCC33);
				y += 14;
				if (state.clear().conditions().isEmpty()) {
					graphics.text(font, Component.translatable("mayhem.admin.clear.none"), left(), y, 0xFF808080);
				}
				for (ClearCondition condition : state.clear().conditions()) {
					graphics.text(font, Component.literal("• ").append(describe(condition)), left(), y, 0xFFFFFFFF);
					y += 18;
				}
				graphics.text(font, Component.translatable("mayhem.admin.clear.add_hint"), left(), height - 64, 0xFFBFC3CC);
			}
			case PLAYERS -> {
				graphics.text(font, Component.translatable("mayhem.admin.players.amount"), left(), 61, 0xFFFFFFFF);
				graphics.text(font, Component.translatable("mayhem.admin.debug.augment"), left(), 83, 0xFFFFFFFF);
				int y = 109;
				for (String name : playerRows()) {
					if (name.equals(ALL_PLAYERS)) {
						graphics.text(font, Component.translatable("mayhem.admin.players.all"), left() + 16, y, 0xFFFFD86B);
						y += 22;
						continue;
					}
					MayhemUi.face(graphics, name, left(), y - 2, 12);
					graphics.text(font, font.plainSubstrByWidth(name, 52), left() + 16, y, 0xFFFFFFFF);
					y += 22;
				}
			}
		}
		graphics.centeredText(font, message, width / 2, height - 20, messageColor);
		super.extractRenderState(graphics);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** 연 단축키를 한 번 더 누르면 닫는다. */
	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		return ScreenToggle.closeOnKey(this, event, com.mayhem.client.AugmentKeys.ADMIN) || super.keyPressed(event);
	}
}
