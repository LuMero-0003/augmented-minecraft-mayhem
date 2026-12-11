package com.mayhem.mixin;

import com.mayhem.race.Races;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 거미 다리: 벽에 붙어 있으면 사다리처럼 오른다(양쪽 사이드, 동기화 속성). */
@Mixin(LivingEntity.class)
public abstract class LivingEntityClimbMixin {
	@Inject(method = "onClimbable", at = @At("RETURN"), cancellable = true)
	private void mayhem$wallClimb(CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValue() && Races.climbsWalls((LivingEntity) (Object) this)) {
			cir.setReturnValue(true);
		}
	}
}
