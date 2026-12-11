package com.mayhem.mining;

import com.mayhem.augment.ModAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 찹트리: 속성 {@code mayhem:tree_fell} = 한 번에 캐는 최대 원목 수(0이면 끔). 도끼로 원목({@code #minecraft:logs})을 캐면
 * 맞닿은(대각선 포함) 원목을 위쪽·옆으로 찾아 함께 캔다. 웅크리면 끈다.
 * 집을 부수지 않도록 이어진 원목 옆에 자연 나뭇잎(플레이어가 놓지 않은 것)이 있을 때만 나무로 본다.
 */
public final class TreeFell {
	private static boolean felling;

	private TreeFell() {
	}

	public static void register() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (!felling && player instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel) {
				fell(serverLevel, serverPlayer, pos, state);
			}
		});
	}

	/** @return 함께 캔 원목 수 */
	public static int fell(ServerLevel level, ServerPlayer player, BlockPos origin, BlockState state) {
		int limit = (int) ModAttributes.value(player, ModAttributes.TREE_FELL);
		if (limit <= 0 || player.isShiftKeyDown() || !state.is(BlockTags.LOGS) || !player.getMainHandItem().is(ItemTags.AXES)) {
			return 0;
		}
		List<BlockPos> logs = new ArrayList<>();
		Set<BlockPos> visited = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		visited.add(origin);
		queue.add(origin);
		boolean leaves = false;
		while (!queue.isEmpty() && logs.size() < limit) {
			BlockPos current = queue.poll();
			for (BlockPos next : BlockPos.betweenClosed(current.offset(-1, 0, -1), current.offset(1, 1, 1))) {
				BlockPos pos = next.immutable();
				if (!visited.add(pos)) {
					continue;
				}
				BlockState found = level.getBlockState(pos);
				if (found.is(BlockTags.LOGS)) {
					if (logs.size() < limit) {
						logs.add(pos);
						queue.add(pos);
					}
				} else if (found.getBlock() instanceof LeavesBlock && !found.getValue(LeavesBlock.PERSISTENT)) {
					leaves = true;
				}
			}
		}
		if (!leaves) {
			return 0;
		}
		int felled = 0;
		felling = true;
		try {
			for (BlockPos pos : logs) {
				if (!player.getMainHandItem().is(ItemTags.AXES)) {
					break;
				}
				if (player.gameMode.destroyBlock(pos)) {
					felled++;
				}
			}
		} finally {
			felling = false;
		}
		return felled;
	}
}
