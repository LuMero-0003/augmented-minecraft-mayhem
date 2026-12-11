package com.mayhem.mixin;

import com.mayhem.alchemy.Alchemy;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownLingeringPotion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** 연금술사: 잔류 물약 구름 반지름 배율. */
@Mixin(ThrownLingeringPotion.class)
public abstract class LingeringPotionMixin {
	@ModifyArg(method = "onHitAsPotion", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/AreaEffectCloud;setRadius(F)V"))
	private float mayhem$radius(float radius) {
		return (float) (radius * Alchemy.radiusScale(((ThrownLingeringPotion) (Object) this).getOwner()));
	}
}
