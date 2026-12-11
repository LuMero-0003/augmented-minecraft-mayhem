package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mayhem.stealth.Assassin;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 암살자: 몹 감지 거리, 뒤치기 치명타, 방어구 관통·내구도 2배. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityStealthMixin {
	@Inject(method = "getVisibilityPercent", at = @At("RETURN"), cancellable = true)
	private void mayhem$detection(ServerLevel level, Entity looker, CallbackInfoReturnable<Double> cir) {
		double scale = Assassin.visibility((LivingEntity) (Object) this);
		if (scale != 1) {
			cir.setReturnValue(cir.getReturnValue() * scale);
		}
	}

	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float mayhem$backstab(float amount, ServerLevel level, DamageSource source, float original) {
		return Assassin.backstab((LivingEntity) (Object) this, source, amount);
	}

	@ModifyExpressionValue(method = "getDamageAfterArmorAbsorb", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getArmorValue()I"))
	private int mayhem$pierceArmor(int armor, DamageSource source, float damage) {
		double pierce = Assassin.armorPierce(source);
		return pierce > 0 ? Math.max(0, armor - (int) Math.round(pierce)) : armor;
	}

	@ModifyArg(method = "getDamageAfterArmorAbsorb", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;hurtArmor(Lnet/minecraft/world/damagesource/DamageSource;F)V"), index = 1)
	private float mayhem$shredArmor(float damage, @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) DamageSource source) {
		return Assassin.armorPierce(source) > 0 ? damage * 2 : damage;
	}
}
