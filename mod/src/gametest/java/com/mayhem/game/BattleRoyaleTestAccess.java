package com.mayhem.game;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** 테스트에서 패키지 내부 진입점을 호출하기 위한 통로. */
public final class BattleRoyaleTestAccess {
	private BattleRoyaleTestAccess() {
	}

	public static void start(MinecraftServer server, List<ServerPlayer> players) {
		BattleRoyale.onStart(server, players, false);
	}

	public static BlockPos randomSurface(ServerLevel level, double x, double z, double radius, List<BlockPos> others,
			double minDistance) {
		return BattleRoyale.randomSurface(level, x, z, radius, others, minDistance);
	}

	public static void tickBorder(MinecraftServer server) {
		BattleRoyale.tickBorder(server);
	}

	/** 공용 보급 통을 지정 위치에 놓는다(축소 없이). */
	public static net.minecraft.world.Container placeSupply(ServerLevel level, BlockPos pos) {
		level.setBlock(pos, net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState(), 3);
		BrRewards.addSupply(level.getServer(), pos);
		return (net.minecraft.world.Container) level.getBlockEntity(pos);
	}

	public static List<StartEffects.Effect> chooseStartEffects(MinecraftServer server) {
		return StartEffects.choose(server);
	}
}