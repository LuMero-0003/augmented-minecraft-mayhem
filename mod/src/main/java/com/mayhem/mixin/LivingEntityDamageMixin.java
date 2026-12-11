package com.mayhem.mixin;

import com.mayhem.combat.DamageHooks;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 피해 면역·배율({@link DamageHooks}), 방패로 막은 피해 알림(철벽). */
@Mixin(LivingEntity.class)
public abstract class LivingEntityDamageMixin {
	@Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
	private void mayhem$immune(ServerLevel level, DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
		if (DamageHooks.immune((LivingEntity) (Object) this, source)) {
			cir.setReturnValue(false);
		}
	}

	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float mayhem$modify(float amount, ServerLevel level, DamageSource source, float original) {
		return DamageHooks.modify((LivingEntity) (Object) this, source, amount);
	}

	@Inject(method = "applyItemBlocking", at = @At("RETURN"))
	private void mayhem$blocked(ServerLevel level, DamageSource source, float amount, CallbackInfoReturnable<Optional<Float>> cir) {
		cir.getReturnValue().ifPresent(blocked -> DamageHooks.onBlocked((LivingEntity) (Object) this, blocked));
	}
}
