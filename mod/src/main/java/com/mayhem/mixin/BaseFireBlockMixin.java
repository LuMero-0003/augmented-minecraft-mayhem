package com.mayhem.mixin;

import com.mayhem.skill.MoreSkills;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 불꽃 질주: 자기가 남긴 불길은 시전자에게 불을 붙이거나 피해를 주지 않는다. */
@Mixin(BaseFireBlock.class)
public abstract class BaseFireBlockMixin {
	@Inject(method = "entityInside", at = @At("HEAD"), cancellable = true)
	private void mayhem$ownDashFire(BlockState state, Level level, BlockPos pos, Entity entity,
			InsideBlockEffectApplier effects, boolean intersects, CallbackInfo ci) {
		if (MoreSkills.isOwnDashFire(level, pos, entity)) {
			ci.cancel();
		}
	}
}
