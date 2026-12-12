package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mayhem.augment.ModAttributes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 화로 장인 {@code mayhem:furnace_master}: 주변 {@link #RADIUS}칸에 이 속성을 가진 플레이어가 있으면 화로·용광로·훈연기가
 * tick마다 한 번 더 돌아 2배 속도(연료도 같은 비율), 결과물을 꺼낼 때 경험치 × (1 + 값).
 */
@Mixin(AbstractFurnaceBlockEntity.class)
public abstract class FurnaceMasterMixin {
	@Unique
	private static final double RADIUS = 8;
	@Unique
	private static boolean mayhem$extraTick;
	@Unique
	private static final ThreadLocal<Double> mayhem$xpScale = ThreadLocal.withInitial(() -> 1.0);

	@Inject(method = "serverTick", at = @At("TAIL"))
	private static void mayhem$fasterNearMaster(ServerLevel level, BlockPos pos, BlockState state, AbstractFurnaceBlockEntity furnace,
			CallbackInfo ci) {
		if (mayhem$extraTick || furnace.isRemoved()) {
			return;
		}
		double radiusSq = RADIUS * RADIUS;
		boolean near = false;
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= radiusSq
					&& ModAttributes.value(player, ModAttributes.FURNACE_MASTER) > 0) {
				near = true;
				break;
			}
		}
		if (!near) {
			return;
		}
		mayhem$extraTick = true;
		try {
			AbstractFurnaceBlockEntity.serverTick(level, pos, level.getBlockState(pos), furnace);
		} finally {
			mayhem$extraTick = false;
		}
	}

	@WrapMethod(method = "awardUsedRecipesAndPopExperience")
	private void mayhem$scaleXp(ServerPlayer player, Operation<Void> original) {
		mayhem$xpScale.set(1 + ModAttributes.value(player, ModAttributes.FURNACE_MASTER));
		try {
			original.call(player);
		} finally {
			mayhem$xpScale.set(1.0);
		}
	}

	@ModifyVariable(method = "createExperience", at = @At("HEAD"), argsOnly = true)
	private static float mayhem$xp(float experience) {
		return (float) (experience * mayhem$xpScale.get());
	}
}
