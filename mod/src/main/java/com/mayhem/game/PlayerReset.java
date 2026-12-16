package com.mayhem.game;

import com.mayhem.Mayhem;
import com.mayhem.augment.ItemGrants;
import com.mayhem.item.BoundItems;
import com.mayhem.mixin.StatsCounterAccessor;
import java.util.List;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.stats.Stat;
import net.minecraft.world.item.ItemStack;

/**
 * 새 게임 시작 시 플레이어 초기화(2026-12-12 결정: 전부): 인벤토리·엔더 상자·제작 칸·커서, 체력·허기·상태 효과·불·공기·얼음,
 * 바닐라 경험치, 스폰 지점, 발전과제, 통계, 귀속 보관함·지급 대기열. 레시피 책은 그대로 둔다.
 */
public final class PlayerReset {
	private PlayerReset() {
	}

	/** 사망 화면인 플레이어를 부활 버튼을 누른 것과 같은 경로로 부활시킨다. 살아 있으면 아무 일도 없다. */
	public static void respawnIfDead(ServerPlayer player) {
		if (player.isDeadOrDying()) {
			player.connection.handleClientCommand(new net.minecraft.network.protocol.game.ServerboundClientCommandPacket(
					net.minecraft.network.protocol.game.ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
		}
	}

	public static void reset(ServerPlayer player) {
		player.closeContainer();
		player.containerMenu.setCarried(ItemStack.EMPTY);
		player.getInventory().clearContent();
		player.getEnderChestInventory().clearContent();
		player.inventoryMenu.getCraftSlots().clearContent();
		player.removeAllEffects();
		player.setHealth(player.getMaxHealth());
		player.getFoodData().setFoodLevel(20);
		player.getFoodData().setSaturation(5F);
		player.setRemainingFireTicks(0);
		player.setTicksFrozen(0);
		player.setAirSupply(player.getMaxAirSupply());
		player.resetFallDistance();
		player.setExperienceLevels(0);
		player.setExperiencePoints(0);
		player.totalExperience = 0;
		player.setRespawnPosition(null, false);
		revokeAdvancements(player);
		resetStats(player);
		BoundItems.clear(player);
		com.mayhem.augment.MiscPassives.clear(player);
		ItemGrants.clearPending(player);
		com.mayhem.item.BackpackItem.clear(player);
		player.inventoryMenu.broadcastFullState();
		Mayhem.LOGGER.info("Reset {} for the new game", player.getPlainTextName());
	}

	private static void revokeAdvancements(ServerPlayer player) {
		PlayerAdvancements advancements = player.getAdvancements();
		for (AdvancementHolder holder : player.level().getServer().getAdvancements().getAllAdvancements()) {
			AdvancementProgress progress = advancements.getOrStartProgress(holder);
			for (String criterion : toList(progress.getCompletedCriteria())) {
				advancements.revoke(holder, criterion);
			}
		}
	}

	private static List<String> toList(Iterable<String> criteria) {
		List<String> list = new java.util.ArrayList<>();
		criteria.forEach(list::add);
		return list;
	}

	private static void resetStats(ServerPlayer player) {
		ServerStatsCounter stats = player.getStats();
		for (Stat<?> stat : List.copyOf(((StatsCounterAccessor) stats).mayhem$stats().keySet())) {
			stats.setValue(player, stat, 0);
		}
		stats.sendStats(player);
	}
}
