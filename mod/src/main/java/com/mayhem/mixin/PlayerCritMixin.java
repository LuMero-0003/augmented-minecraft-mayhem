package com.mayhem.mixin;

import com.mayhem.combat.DamageCredit;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 바닐라 낙하 치명타 기록(피해량 표시의 x1.5): Player.attack은 끝까지 당긴 공격에서만 이 판정을 부른다. */
@Mixin(Player.class)
public abstract class PlayerCritMixin {
	@Inject(method = "canCriticalAttack", at = @At("RETURN"))
	private void mayhem$vanillaCrit(Entity target, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) {
			DamageCredit.noteVanillaCrit((Player) (Object) this, target);
		}
	}
}
