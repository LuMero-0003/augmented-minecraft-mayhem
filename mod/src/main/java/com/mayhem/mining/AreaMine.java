package com.mayhem.mining;

import com.mayhem.augment.ModAttributes;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 광부 10단계: 속성 {@code mayhem:area_mine} &gt; 0이면 곡괭이로 블록을 캘 때 바라보는 면 기준 3×3을 함께 캔다.
 * 면은 시선으로 정한다(위·아래를 45° 넘게 보면 수평면, 아니면 시선 수평 방향에 수직인 면). 웅크리면 끈다.
 * 가운데 블록보다 단단한 블록·부술 수 없는 블록·도구가 맞지 않는 블록은 건너뛴다. 블록마다 바닐라 destroyBlock(내구도·행운 그대로).
 */
public final class AreaMine {
	private static boolean mining;

	private AreaMine() {
	}

	public static void register() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (!mining && player instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel) {
				mine(serverLevel, serverPlayer, pos, state);
			}
		});
	}

	public static boolean isMining() {
		return mining;
	}

	/** @return 함께 캔 블록 수 */
	public static int mine(ServerLevel level, ServerPlayer player, BlockPos origin, BlockState state) {
		if (ModAttributes.value(player, ModAttributes.AREA_MINE) <= 0 || player.isShiftKeyDown()
				|| !player.getMainHandItem().is(ItemTags.PICKAXES)) {
			return 0;
		}
		Direction.Axis axis = Math.abs(player.getXRot()) > 45 ? Direction.Axis.Y : player.getDirection().getAxis();
		float hardness = state.getDestroySpeed(level, origin);
		int mined = 0;
		mining = true;
		try {
			for (int a = -1; a <= 1; a++) {
				for (int b = -1; b <= 1; b++) {
					if (a == 0 && b == 0) {
						continue;
					}
					BlockPos pos = switch (axis) {
						case X -> origin.offset(0, a, b);
						case Y -> origin.offset(a, 0, b);
						case Z -> origin.offset(a, b, 0);
					};
					BlockState target = level.getBlockState(pos);
					float targetHardness = target.getDestroySpeed(level, pos);
					if (target.isAir() || targetHardness < 0 || targetHardness > hardness
							|| (target.requiresCorrectToolForDrops() && !player.hasCorrectToolForDrops(target))) {
						continue;
					}
					if (!player.getMainHandItem().is(ItemTags.PICKAXES)) {
						return mined;
					}
					if (player.gameMode.destroyBlock(pos)) {
						mined++;
					}
				}
			}
		} finally {
			mining = false;
		}
		return mined;
	}
}
