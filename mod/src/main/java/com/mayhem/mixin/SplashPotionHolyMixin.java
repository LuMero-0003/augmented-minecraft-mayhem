package com.mayhem.mixin;

import com.mayhem.alchemy.Alchemy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 성직자 성수: 투척 물약의 즉시 효과({@link Alchemy#allowInstant}). 지속 효과는 LivingEntityEffectMixin이 막는다. */
@Mixin(ThrownSplashPotion.class)
public abstract class SplashPotionHolyMixin {
	/** 성수: 아군에게 해로운 즉시 효과를 막는다 */
	@com.llamalad7.mixinextras.injector.v2.WrapWithCondition(method = "onHitAsPotion", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/effect/MobEffect;applyInstantaneousEffect(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;"
					+ "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/LivingEntity;ID)V"))
	private boolean mayhem$holyInstant(MobEffect effect, ServerLevel level, Entity source, Entity owner, LivingEntity target, int amplifier,
			double scale) {
		return Alchemy.allowInstant(target, effect);
	}
}
