package com.mayhem.augment;

import com.mayhem.Mayhem;
import com.mayhem.game.GamePhase;
import com.mayhem.game.GameState;
import java.util.Map;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 모드 발전과제 탭 "마인크래프트: 아수라장"(data/mayhem/advancement/). 자식 발전과제는 조건 {@code minecraft:impossible}
 * ("done")이고 여기서 직접 준다. 증강 상태가 저장될 때마다(AugmentService.save) RUNNING이면 확인한다.
 * 새 게임 시작 때 PlayerReset이 발전과제를 비우므로 게임마다 다시 얻는다.
 */
public final class ModAdvancements {
	public static final Identifier ROOT = Mayhem.id("root");
	public static final Identifier DIAMOND_AUGMENT = Mayhem.id("diamond_augment");
	public static final Identifier EMERALD_AUGMENT = Mayhem.id("emerald_augment");
	public static final Identifier MINER_SYNERGY = Mayhem.id("miner_synergy");
	private static final String CRITERION = "done";

	private ModAdvancements() {
	}

	public static void check(ServerPlayer player, PlayerAugmentData data) {
		MinecraftServer server = player.level().getServer();
		if (GameState.get(server).phase() != GamePhase.RUNNING) {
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
		if (synergyActive(server, data, "miner")) {
			award(player, MINER_SYNERGY);
		}
	}

	/** 시너지 첫 단계가 지금 켜져 있는지(현재 모드 기준). */
	private static boolean synergyActive(MinecraftServer server, PlayerAugmentData data, String tag) {
		Map<String, Integer> counts = AugmentService.tagCounts(server, data);
		int count = counts.getOrDefault(tag, 0);
		boolean battleRoyale = GameState.get(server).battleRoyale();
		return AugmentRegistry.synergies(server).get(ResourceKey.create(AugmentRegistry.SYNERGY_KEY, Mayhem.id(tag)))
				.map(holder -> {
					var synergy = holder.value();
					for (int i = 0; i < synergy.levels().size(); i++) {
						if (synergy.isActive(i, count, battleRoyale)) {
							return true;
						}
					}
					return false;
				}).orElse(false);
	}

	public static void award(ServerPlayer player, Identifier id) {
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
