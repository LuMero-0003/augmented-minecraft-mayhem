package com.mayhem.mixin;

import com.mayhem.augment.ModAttributes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 오뚝이 {@code mayhem:keep_xp}: 사망 시 경험치 구슬을 떨구지 않는다(부활 때 SimplePassives가 레벨을 되돌린다). */
@Mixin(Player.class)
public abstract class PlayerXpMixin {
	@Inject(method = "getBaseExperienceReward", at = @At("HEAD"), cancellable = true)
	private void mayhem$keepXp(ServerLevel level, CallbackInfoReturnable<Integer> cir) {
		if (ModAttributes.value((Player) (Object) this, ModAttributes.KEEP_XP) > 0) {
			cir.setReturnValue(0);
		}
	}
}