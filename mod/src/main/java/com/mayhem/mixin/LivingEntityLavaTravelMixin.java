package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mayhem.mobility.LavaSwim;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** 용암 수영(LavaSwim): 용암 안 이동을 물 이동 계산으로 바꾼다. 서버·클라이언트 공용. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityLavaTravelMixin {
	@Shadow
	protected abstract void travelInWater(Vec3 input, double baseGravity, boolean isFalling, double oldY);

	@WrapOperation(method = "travelInFluid", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;travelInLava(Lnet/minecraft/world/phys/Vec3;DZD)V"))
	private void mayhem$swimInLava(LivingEntity self, Vec3 input, double baseGravity, boolean isFalling, double oldY,
			Operation<Void> original) {
		if (LavaSwim.has(self)) {
			travelInWater(input, baseGravity, isFalling, oldY);
		} else {
			original.call(self, input, baseGravity, isFalling, oldY);
		}
	}
}
