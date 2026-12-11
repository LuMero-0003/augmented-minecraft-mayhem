package com.mayhem.mixin;

import com.mayhem.combat.Archery;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 쇠뇌수: 쇠뇌 장전 시간에도 당기는 시간 배율을 적용한다(속성 동기화로 양쪽 사이드 같은 값). */
@Mixin(CrossbowItem.class)
public abstract class CrossbowChargeMixin {
	@Inject(method = "getChargeDuration", at = @At("RETURN"), cancellable = true)
	private static void mayhem$chargeTime(ItemStack stack, LivingEntity entity, CallbackInfoReturnable<Integer> cir) {
		double scale = Archery.drawScale(entity, stack);
		if (scale != 1) {
			cir.setReturnValue(Math.max(1, (int) Math.round(cir.getReturnValue() * scale)));
		}
	}
}
