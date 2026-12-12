package com.mayhem.mixin;

import com.mayhem.augment.MiscPassives;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 허수아비: 지켜지는 농지는 밟아도 흙으로 돌아가지 않는다(낙하 피해 계산은 바닐라 Block.fallOn 그대로). */
@Mixin(FarmlandBlock.class)
public abstract class FarmlandScarecrowMixin extends Block {
	protected FarmlandScarecrowMixin(Properties properties) {
		super(properties);
	}

	@Inject(method = "fallOn", at = @At("HEAD"), cancellable = true)
	private void mayhem$scarecrow(Level level, BlockState state, BlockPos pos, Entity entity, double fallDistance, CallbackInfo ci) {
		if (level instanceof ServerLevel serverLevel && MiscPassives.guarded(serverLevel, pos)) {
			super.fallOn(level, state, pos, entity, fallDistance);
			ci.cancel();
		}
	}
}