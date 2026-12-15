package com.mayhem.mixin;

import com.mayhem.combat.DamageHooks;
import com.mayhem.combat.Guards;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 수호자 8: 방패가 무력화되지 않는다. 방패 수련: 무력화 시간 절반. 절대 방어: 내구도가 닳지 않는다. */
@Mixin(BlocksAttacks.class)
public abstract class BlocksAttacksMixin {
	@Inject(method = "disable", at = @At("HEAD"), cancellable = true)
	private void mayhem$keepShield(ServerLevel level, LivingEntity entity, float seconds, ItemStack stack, CallbackInfo ci) {
		if (DamageHooks.shieldUnbreakable(entity)) {
			ci.cancel();
		}
	}

	@ModifyVariable(method = "disable", at = @At("HEAD"), argsOnly = true)
	private float mayhem$shortenDisable(float seconds, ServerLevel level, LivingEntity entity) {
		return seconds * Guards.disableScale(entity);
	}

	@Inject(method = "hurtBlockingItem", at = @At("HEAD"), cancellable = true)
	private void mayhem$keepDurability(Level level, ItemStack stack, LivingEntity entity, InteractionHand hand, float damage, CallbackInfo ci) {
		if (Guards.perfectGuard(entity)) {
			ci.cancel();
		}
	}
}
