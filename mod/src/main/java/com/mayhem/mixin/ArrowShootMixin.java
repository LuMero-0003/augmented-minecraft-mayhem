package com.mayhem.mixin;

import com.mayhem.combat.Archery;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 활·쇠뇌가 화살 속도를 정한 직후 궁수 효과를 적용한다({@link Archery#onShot}). */
@Mixin({BowItem.class, CrossbowItem.class})
public abstract class ArrowShootMixin {
	@Inject(method = "shootProjectile", at = @At("TAIL"))
	private void mayhem$archery(LivingEntity shooter, Projectile projectile, int index, float velocity, float inaccuracy,
			float angle, LivingEntity target, CallbackInfo ci) {
		if (projectile instanceof AbstractArrow arrow && !shooter.level().isClientSide()) {
			Archery.onShot(shooter, arrow);
		}
	}
}
