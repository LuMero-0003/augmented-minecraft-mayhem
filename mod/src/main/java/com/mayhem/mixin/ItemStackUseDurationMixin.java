package com.mayhem.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 미식가 2 eat_speed(동기화 속성): 음식 먹는 시간 감소(farm/Gourmet) */
@Mixin(ItemStack.class)
public abstract class ItemStackUseDurationMixin {
	@Inject(method = "getUseDuration", at = @At("RETURN"), cancellable = true)
	private void mayhem$eatSpeed(LivingEntity entity, CallbackInfoReturnable<Integer> cir) {
		int duration = cir.getReturnValueI();
		int changed = com.mayhem.farm.Gourmet.useDuration(entity, (ItemStack) (Object) this, duration);
		if (changed != duration) {
			cir.setReturnValue(changed);
		}
	}
}
