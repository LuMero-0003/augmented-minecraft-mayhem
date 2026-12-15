package com.mayhem.augment;

import com.mayhem.Mayhem;
import com.mayhem.game.GameState;
import java.util.Map;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 모드 발전과제 탭 "마인크래프트: 아수라장"(data/mayhem/advancement/). 자식 발전과제는 조건 {@code minecraft:impossible}
 * ("done")이고 여기서 직접 준다. 보유 증강·시너지 조건은 증강 상태가 저장될 때마다(AugmentService.save) {@link #check}가,
 * 나머지는 그 일이 일어난 곳에서 {@link #award}를 부른다. 게임 진행 중에만 준다.
 * 새 게임 시작 때 PlayerReset이 발전과제를 비우므로 게임마다 다시 얻는다.
 */
public final class ModAdvancements {
	public static final Identifier ROOT = Mayhem.id("root");
	public static final Identifier DIAMOND_AUGMENT = Mayhem.id("diamond_augment");
	public static final Identifier EMERALD_AUGMENT = Mayhem.id("emerald_augment");
	public static final Identifier MINER_SYNERGY = Mayhem.id("miner_synergy");
	public static final Identifier SYNERGY_BURST = Mayhem.id("synergy_burst");
	public static final Identifier SYNERGY_MASTER = Mayhem.id("synergy_master");
	public static final Identifier CHEAT_PENALTY = Mayhem.id("cheat_penalty");
	public static final Identifier BAN_WAVE = Mayhem.id("ban_wave");
	public static final Identifier ELITE_HUNTER = Mayhem.id("elite_hunter");
	public static final Identifier POLYMORPH = Mayhem.id("polymorph");
	public static final Identifier FIRST_SUPPLY = Mayhem.id("first_supply");
	public static final Identifier FIRST_BLOOD = Mayhem.id("first_blood");
	public static final Identifier LAST_STANDING = Mayhem.id("last_standing");
	/** 시너지 폭발: 동시에 켜진 시너지 수 */
	public static final int SYNERGY_BURST_COUNT = 5;
	/** 끝을 본 자: 현재 모드의 마지막 단계가 증강 이 수 이상을 요구하는 시너지만 센다 */
	public static final int SYNERGY_MASTER_MIN = 6;
	private static final String CRITERION = "done";

	private ModAdvancements() {
	}

	public static void check(ServerPlayer player, PlayerAugmentData data) {
		MinecraftServer server = player.level().getServer();
		if (!GameState.get(server).isPlaying()) {
			return;
		}
		boolean diamond = false;
		boolean emerald = false;
		for (Identifier owned : data.owned().keySet()) {
			AugmentTier tier = AugmentRegistry.get(server, owned).map(AugmentDefinition::tier).orElse(null);
			diamond |= tier == AugmentTier.DIAMOND;
			emerald |= tier == AugmentTier.EMERALD;
		}
		if (diamond) {
			award(player, DIAMOND_AUGMENT);
		}
		if (emerald) {
			award(player, EMERALD_AUGMENT);
		}
		checkSynergies(player, data);
	}

	/** 시너지 조건(현재 모드에서 켜질 수 있는 단계만 본다). */
	private static void checkSynergies(ServerPlayer player, PlayerAugmentData data) {
		MinecraftServer server = player.level().getServer();
		Map<String, Integer> counts = AugmentService.tagCounts(server, data);
		boolean battleRoyale = GameState.get(server).battleRoyale();
		int active = 0;
		boolean finished = false;
		for (var holder : AugmentRegistry.synergies(server).listElements().toList()) {
			String tag = holder.key().identifier().getPath();
			int count = counts.getOrDefault(tag, 0);
			var levels = holder.value().levels().stream().filter(level -> level.mode().allows(battleRoyale)).toList();
			if (levels.isEmpty() || count < levels.getFirst().count()) {
				continue;
			}
			active++;
			// 6단계가 배틀로얄에만 있는 시너지(수호자)는 야생에서 5단계를 켜도 치지 않는다(levels가 현재 모드 단계만 담음)
			finished |= levels.getLast().count() >= SYNERGY_MASTER_MIN && count >= levels.getLast().count();
			if (tag.equals("miner")) {
				award(player, MINER_SYNERGY);
			} else if (tag.equals("cheat")) {
				award(player, CHEAT_PENALTY);
			}
		}
		if (active >= SYNERGY_BURST_COUNT) {
			award(player, SYNERGY_BURST);
		}
		if (finished) {
			award(player, SYNERGY_MASTER);
		}
	}

	/** 게임 진행 중이면 준다(이미 달성했으면 아무 일도 없음). */
	public static void award(ServerPlayer player, Identifier id) {
		if (!GameState.get(player.level().getServer()).isPlaying()) {
			return;
		}
		AdvancementHolder holder = player.level().getServer().getAdvancements().get(id);
		if (holder == null) {
			Mayhem.LOGGER.warn("Missing advancement {}", id);
			return;
		}
		if (!player.getAdvancements().getOrStartProgress(holder).isDone()) {
			player.getAdvancements().award(holder, CRITERION);
		}
	}
}
