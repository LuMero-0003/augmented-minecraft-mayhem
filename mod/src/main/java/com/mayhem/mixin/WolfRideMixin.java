package com.mayhem.mixin;

import com.mayhem.pet.Companions;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 울프 라이더: 주인이 우클릭하면 탑승(웅크리기·먹이를 들면 바닐라 그대로: 앉히기·먹이 주기). */
@Mixin(Wolf.class)
public abstract class WolfRideMixin {
	@Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
	private void mayhem$ride(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		Wolf self = (Wolf) (Object) this;
		if (!Companions.rideable(self) || !self.isOwnedBy(player) || player.isSecondaryUseActive() || self.isVehicle()
				|| self.isFood(player.getItemInHand(hand)) || player.isPassenger()) {
			return;
		}
		if (!self.level().isClientSide()) {
			self.setOrderedToSit(false);
			self.setTarget(null);
			player.startRiding(self);
		}
		cir.setReturnValue(InteractionResult.SUCCESS);
	}
}
