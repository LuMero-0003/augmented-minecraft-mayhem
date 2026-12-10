package com.mayhem.mining;

import com.mayhem.Mayhem;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 광맥 채굴: 속성 {@code mayhem:vein_mine} = 한 번에 캐는 최대 블록 수(0이면 끔).
 * 광석({@code c:ores})을 캐면 맞닿은(대각선 포함) 같은 블록을 최대 수까지 함께 캔다. 웅크리면 끈다.
 * 블록마다 바닐라 {@code destroyBlock}을 거치므로 도구 내구도·행운·자동 제련·경험치가 그대로 적용되고, 도구가 부서지면 멈춘다.
 */
public final class VeinMine {
	public static final Holder<Attribute> ATTRIBUTE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("vein_mine"), new RangedAttribute("attribute.name.mayhem.vein_mine", 0.0, 0.0, 128.0));
	private static boolean mining;

	private VeinMine() {
	}

	public static void register() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (!mining && player instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel) {
				mine(serverLevel, serverPlayer, pos, state);
			}
		});
	}

	public static int limit(ServerPlayer player) {
		AttributeInstance instance = player.getAttribute(ATTRIBUTE);
		return instance == null ? 0 : (int) Math.floor(instance.getValue());
	}

	/** 이미 캔 pos에서 이어진 같은 광석을 캔다. @return 추가로 캔 블록 수 */
	public static int mine(ServerLevel level, ServerPlayer player, BlockPos origin, BlockState state) {
		int limit = limit(player);
		if (limit <= 1 || player.isShiftKeyDown() || !state.is(MiningBonus.ORES)) {
			return 0;
		}
		Block block = state.getBlock();
		Set<BlockPos> visited = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		visited.add(origin);
		queue.add(origin);
		int mined = 0;
		mining = true;
		try {
			while (!queue.isEmpty() && mined < limit - 1) {
				BlockPos current = queue.poll();
				for (BlockPos next : BlockPos.betweenClosed(current.offset(-1, -1, -1), current.offset(1, 1, 1))) {
					if (mined >= limit - 1) {
						break;
					}
					BlockPos pos = next.immutable();
					if (!visited.add(pos) || !level.getBlockState(pos).is(block)) {
						continue;
					}
					if (player.getMainHandItem().isEmpty() && !player.hasCorrectToolForDrops(level.getBlockState(pos))) {
						return mined;
					}
					if (!player.gameMode.destroyBlock(pos)) {
						continue;
					}
					mined++;
					queue.add(pos);
				}
			}
		} finally {
			mining = false;
		}
		return mined;
	}
}
