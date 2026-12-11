package com.mayhem.mixin;

import com.mayhem.wild.Wild;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 야생 2단계: 음식으로 붙는 효과임을 표시한다(해로운 효과 차단은 Wild.allow). */
@Mixin(ApplyStatusEffectsConsumeEffect.class)
public abstract class ConsumeEffectMixin {
	@Inject(method = "apply", at = @At("HEAD"))
	private void mayhem$begin(Level level, ItemStack stack, LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
		Wild.beginFoodEffects(stack.has(DataComponents.FOOD));
	}

	@Inject(method = "apply", at = @At("RETURN"))
	private void mayhem$end(Level level, ItemStack stack, LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
		Wild.endFoodEffects();
	}
}
