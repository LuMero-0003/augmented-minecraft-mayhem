package com.mayhem.mixin;

import com.mayhem.wild.Wild;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 야생 2단계: 음식 포화도 추가. */
@Mixin(FoodProperties.class)
public abstract class FoodPropertiesMixin {
	@Inject(method = "onConsume", at = @At("RETURN"))
	private void mayhem$saturation(Level level, LivingEntity entity, ItemStack stack, Consumable consumable, CallbackInfo ci) {
		Wild.afterEat(entity, (FoodProperties) (Object) this);
		com.mayhem.augment.SimplePassives.afterEat(entity, stack);
	}
}
