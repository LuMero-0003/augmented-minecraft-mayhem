package com.mayhem.mixin;

import com.mayhem.game.BattleRoyale;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 배틀로얄에서 차원 이동 금지 옵션이 켜져 있으면 플레이어의 포탈 사용을 막는다. */
@Mixin(Entity.class)
public abstract class EntityPortalMixin {
	@Inject(method = "canUsePortal", at = @At("HEAD"), cancellable = true)
	private void mayhem$blockPortal(boolean allowPassengers, CallbackInfoReturnable<Boolean> cir) {
		if ((Object) this instanceof ServerPlayer player && BattleRoyale.blocksDimensionTravel(player.level().getServer())) {
			cir.setReturnValue(false);
		}
	}
}
