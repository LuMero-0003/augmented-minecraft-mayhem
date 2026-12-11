package com.mayhem.mixin;

import com.mayhem.combat.DamageHooks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 수호자 5단계: 방패가 무력화되지 않는다. */
@Mixin(BlocksAttacks.class)
public abstract class BlocksAttacksMixin {
	@Inject(method = "disable", at = @At("HEAD"), cancellable = true)
	private void mayhem$keepShield(ServerLevel level, LivingEntity entity, float seconds, ItemStack stack, CallbackInfo ci) {
		if (DamageHooks.shieldUnbreakable(entity)) {
			ci.cancel();
		}
	}
}
