package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mayhem.skill.Voidwalker;
import com.mayhem.wild.Sailor;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 던진 삼지창: 고정 피해 8에 공격력·투사체 피해 보너스를 더한다(wild/Sailor). 블랙홀 화살은 포세이돈이 있을 때만. */
@Mixin(ThrownTrident.class)
public abstract class ThrownTridentMixin {
	@ModifyExpressionValue(method = "onHitEntity", at = @At(value = "CONSTANT", args = "floatValue=8.0"))
	private float mayhem$damage(float damage) {
		return Sailor.throwDamage((ThrownTrident) (Object) this, damage);
	}

	@Inject(method = "onHitEntity", at = @At("HEAD"))
	private void mayhem$blackHole(EntityHitResult hit, CallbackInfo ci) {
		Voidwalker.onArrowHit((AbstractArrow) (Object) this, hit.getEntity().getBoundingBox().getCenter());
	}
}
