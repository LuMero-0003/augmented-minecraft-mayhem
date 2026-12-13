package com.mayhem.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 방랑자: 침대 없이 잠든 자리를 깨우지 않는다(wild/Vagabond, 동기화 속성이라 양쪽 사이드 같은 판정) */
@Mixin(LivingEntity.class)
public abstract class LivingEntityBedMixin {
	@Inject(method = "checkBedExists", at = @At("HEAD"), cancellable = true)
	private void mayhem$vagabond(CallbackInfoReturnable<Boolean> cir) {
		if (com.mayhem.wild.Vagabond.sleepsAnywhere((LivingEntity) (Object) this)) {
			cir.setReturnValue(true);
		}
	}
}
