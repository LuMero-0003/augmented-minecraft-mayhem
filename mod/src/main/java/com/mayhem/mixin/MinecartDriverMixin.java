package com.mayhem.mixin;

import com.mayhem.augment.ModAttributes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.OldMinecartBehavior;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 수레 운전사 {@code mayhem:cart_driver}: 탄 광산 수레 최고 속도 × (1 + 값)(바닐라 기본 수레 동작). */
@Mixin(OldMinecartBehavior.class)
public abstract class MinecartDriverMixin {
	@Inject(method = "getMaxSpeed", at = @At("RETURN"), cancellable = true)
	private void mayhem$faster(ServerLevel level, CallbackInfoReturnable<Double> cir) {
		AbstractMinecart cart = ((MinecartBehaviorAccessor) this).mayhem$minecart();
		if (cart.getFirstPassenger() instanceof Player player) {
			double bonus = ModAttributes.value(player, ModAttributes.CART_DRIVER);
			if (bonus > 0) {
				cir.setReturnValue(cir.getReturnValue() * (1 + bonus));
			}
		}
	}
}
