package com.mayhem.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/**
 * 배틀로얄 시작 위치(2026-12-14): 첫 자기장 중앙(지정 또는 지난 판과 겹치지 않는 무작위), 참가자 배치(흩어 놓기·팀별·중앙),
 * 기본템 지급.
 */
public final class BrArena {
	private static final int CENTER_ATTEMPTS = 48;

	private BrArena() {
	}

	/** 첫 자기장 중앙. 지정된 중앙을 쓰면 그 자리, 아니면 지난 판들의 첫 자기장 범위와 겹치지 않는 곳(바다 피함). */
	static double[] pickCenter(MinecraftServer server, BattleRoyaleSettings settings, RandomSource random) {
		BrOptions options = settings.options();
		if (options.useCenter() && options.centerSet()) {
			return new double[] {options.centerX() + 0.5, options.centerZ() + 0.5};
		}
		ServerLevel level = server.overworld();
		BlockPos spawn = level.getRespawnData().pos();
		List<MatchSettings.Area> used = MatchSettings.get(server).usedAreas();
		int size = settings.borderStart();
		double[] fallback = null;
		for (int attempt = 0; attempt < CENTER_ATTEMPTS; attempt++) {
			// 처음에는 스폰 근처, 실패할수록 멀리(한 변 길이 단위로 바깥 고리)
			int ring = attempt / 6;
			double distance = ring == 0 ? random.nextDouble() * size / 4.0 : (ring + random.nextDouble() * 0.5) * size * 1.1;
			double angle = random.nextDouble() * Math.PI * 2;
			double x = spawn.getX() + 0.5 + Math.cos(angle) * distance;
			double z = spawn.getZ() + 0.5 + Math.sin(angle) * distance;
			if (Math.abs(x) + size > 29_000_000 || Math.abs(z) + size > 29_000_000) {
				continue;
			}
			boolean free = used.stream().noneMatch(a -> a.overlaps(x, z, size));
			if (!free) {
				continue;
			}
			if (fallback == null) {
				fallback = new double[] {x, z};
			}
			if (!level.getBiome(BlockPos.containing(x, 64, z)).is(BiomeTags.IS_OCEAN)) {
				return new double[] {x, z};
			}
		}
		return fallback != null ? fallback : new double[] {spawn.getX() + 0.5, spawn.getZ() + 0.5};
	}

	static void remember(MinecraftServer server, double x, double z, int size) {
		MatchSettings.get(server).addUsedArea(new MatchSettings.Area((int) Math.floor(x), (int) Math.floor(z), size));
	}

	/** 참가자 배치. 무작위 스폰이면 팀마다 한 자리(팀원은 그 근처), 아니면 전원 중앙. */
	static void place(ServerLevel level, BattleRoyaleSettings settings, BattleRoyaleRun run, List<ServerPlayer> players,
			double centerX, double centerZ) {
		if (!settings.options().randomSpawn()) {
			for (ServerPlayer player : players) {
				BattleRoyale.teleport(player, level, BattleRoyale.randomSurface(level, centerX, centerZ, 6, List.of(), 0));
			}
			return;
		}
		Map<Integer, List<ServerPlayer>> groups = new java.util.TreeMap<>();
		for (ServerPlayer player : players) {
			groups.computeIfAbsent(run.teamOf(player.getStringUUID()), k -> new ArrayList<>()).add(player);
		}
		double minDistance = Math.min(64, settings.borderStart() / (2.0 * Math.sqrt(Math.max(1, groups.size()))));
		List<BlockPos> used = new ArrayList<>();
		for (List<ServerPlayer> group : groups.values()) {
			BlockPos anchor = BattleRoyale.randomSurface(level, centerX, centerZ, settings.borderStart() / 2.0 - 16, used,
					minDistance);
			used.add(anchor);
			for (int i = 0; i < group.size(); i++) {
				BlockPos pos = i == 0 ? anchor : BattleRoyale.randomSurface(level, anchor.getX() + 0.5, anchor.getZ() + 0.5,
						3, List.of(), 0);
				BattleRoyale.teleport(group.get(i), level, pos);
			}
		}
	}

	/** 기본템 지급(인벤토리가 차면 지급 대기열). */
	static void giveKit(MinecraftServer server, List<ServerPlayer> players) {
		List<ItemStack> kit = MatchSettings.get(server).kit();
		if (kit.isEmpty()) {
			return;
		}
		for (ServerPlayer player : players) {
			for (ItemStack stack : kit) {
				// 방어구는 빈 칸이면 바로 입힌다
				net.minecraft.world.entity.EquipmentSlot slot = player.getEquipmentSlotForItem(stack);
				if (slot.isArmor() && player.getItemBySlot(slot).isEmpty()) {
					player.setItemSlot(slot, stack.copy());
				} else {
					com.mayhem.augment.ItemGrants.give(player, stack.copy());
				}
			}
		}
	}
}
