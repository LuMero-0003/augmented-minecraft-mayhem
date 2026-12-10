package com.mayhem.mixin;

import com.mayhem.pet.Companions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 울프 라이더: 탑승한 주인이 늑대를 조종한다. */
@Mixin(Mob.class)
public abstract class MobRidingMixin {
	@Inject(method = "getControllingPassenger", at = @At("HEAD"), cancellable = true)
	private void mayhem$rider(CallbackInfoReturnable<LivingEntity> cir) {
		Entity self = (Entity) (Object) this;
		if (Companions.rideable(self) && self.getFirstPassenger() instanceof Player player) {
			cir.setReturnValue(player);
		}
	}
}
