package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mayhem.item.ModItems;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 표식 mayhem:infinite가 있는 폭죽은 사용(겉날개 가속·설치)해도 줄지 않는다. */
@Mixin(FireworkRocketItem.class)
public abstract class FireworkInfiniteMixin {
	@WrapOperation(method = "use", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/ItemStack;consume(ILnet/minecraft/world/entity/LivingEntity;)V"))
	private void mayhem$keepOnUse(ItemStack stack, int amount, LivingEntity user, Operation<Void> original) {
		if (!stack.has(ModItems.INFINITE)) {
			original.call(stack, amount, user);
		}
	}

	@WrapOperation(method = "useOn", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;shrink(I)V"))
	private void mayhem$keepOnPlace(ItemStack stack, int amount, Operation<Void> original) {
		if (!stack.has(ModItems.INFINITE)) {
			original.call(stack, amount);
		}
	}
}
