package com.mayhem.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mayhem.mobility.LavaSwim;
import net.minecraft.client.renderer.fog.environment.LavaFogEnvironment;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 용암 수영(LavaSwim): 용암 속 안개를 화염 저항이 있을 때와 같게 한다. */
@Mixin(LavaFogEnvironment.class)
public abstract class LavaFogMixin {
	@WrapOperation(method = "setupFog", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;hasEffect(Lnet/minecraft/core/Holder;)Z"))
	private boolean mayhem$lavaSwimFog(LivingEntity entity, Holder<MobEffect> effect, Operation<Boolean> original) {
		return original.call(entity, effect) || (effect == MobEffects.FIRE_RESISTANCE && LavaSwim.has(entity));
	}
}
