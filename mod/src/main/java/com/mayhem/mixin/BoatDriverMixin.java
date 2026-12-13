package com.mayhem.mixin;

import com.mayhem.augment.ModAttributes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 수레 운전사 {@code mayhem:cart_driver}(동기화): 보트 전진 가속 × (1 + 값). 보트는 조종하는 클라이언트가 계산한다. */
@Mixin(AbstractBoat.class)
public abstract class BoatDriverMixin {
	@Shadow
	private boolean inputUp;

	@Inject(method = "controlBoat", at = @At("TAIL"))
	private void mayhem$faster(CallbackInfo ci) {
		AbstractBoat boat = (AbstractBoat) (Object) this;
		if (!inputUp || !(boat.getControllingPassenger() instanceof Player player)) {
			return;
		}
		// 항해사 2·해적 깃발 boat_speed(2026-12-14)는 보트에만
		double bonus = ModAttributes.value(player, ModAttributes.CART_DRIVER) + ModAttributes.value(player, ModAttributes.BOAT_SPEED);
		if (bonus <= 0) {
			return;
		}
		float extra = (float) (0.04F * bonus);
		float yaw = boat.getYRot() * Mth.DEG_TO_RAD;
		boat.setDeltaMovement(boat.getDeltaMovement().add(Mth.sin(-yaw) * extra, 0, Mth.cos(yaw) * extra));
	}
}
