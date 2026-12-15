package com.mayhem.mixin;

import com.mayhem.alchemy.Alchemy;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 연금술사: 물약 효과 지속·강화·자기 해로운 효과 면역({@link Alchemy}). */
@Mixin(LivingEntity.class)
public abstract class LivingEntityEffectMixin {
	@Inject(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
			at = @At("HEAD"), cancellable = true)
	private void mayhem$selfImmune(MobEffectInstance effect, Entity source, CallbackInfoReturnable<Boolean> cir) {
		if (!Alchemy.allow((LivingEntity) (Object) this, effect) || !com.mayhem.wild.Wild.allow((LivingEntity) (Object) this, effect)
				|| !com.mayhem.combat.Guards.allowEffect((LivingEntity) (Object) this, effect)) {
			cir.setReturnValue(false);
		}
	}

	@ModifyVariable(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
			at = @At("HEAD"), argsOnly = true)
	private MobEffectInstance mayhem$modify(MobEffectInstance effect) {
		return com.mayhem.augment.SimplePassives.antidote((LivingEntity) (Object) this, Alchemy.modify((LivingEntity) (Object) this, effect));
	}
}
