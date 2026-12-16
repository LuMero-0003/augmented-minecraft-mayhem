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

	/** 접속 끊김 탈락을 바로 처리한다(지금 인벤토리를 pos의 상자로). */
	public static void forfeit(ServerPlayer player, BlockPos pos) {
		List<net.minecraft.world.item.ItemStack> items = new java.util.ArrayList<>();
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			items.add(player.getInventory().getItem(i).copy());
		}
		BrRespawn.forfeit(player.level().getServer(), player.getUUID(), new BrRespawn.Left(0, items, pos));
	}

	/** 서버를 다시 켠 것처럼 메모리 상태만 지운다. */
	public static void clearMemory() {
		BrRespawn.reset();
	}

	public static void join(ServerPlayer player) {
		BrRespawn.onJoin(player);
	}

	/** BrRespawn의 1초 처리를 지정한 tick에 실행한 것처럼 부른다. */
	public static void tickSecond(MinecraftServer server, long now) {
		BrRespawn.tickSecond(server, now);
	}

	/** 접속했을 때의 배틀로얄 처리(늦게 들어온 사람은 관전) */
	public static void connect(ServerPlayer player) {
		BattleRoyale.onJoin(player);
	}

	public static void dropChest(ServerLevel level, BlockPos pos, List<net.minecraft.world.item.ItemStack> items) {
		BrRespawn.dropChest(level, pos, items);
	}
}