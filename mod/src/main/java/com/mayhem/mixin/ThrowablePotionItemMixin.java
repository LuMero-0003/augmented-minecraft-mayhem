package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mayhem.alchemy.Alchemy;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ThrowablePotionItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 연금술사 5단계: 투척·잔류 물약을 확률로 소모하지 않는다. */
@Mixin(ThrowablePotionItem.class)
public abstract class ThrowablePotionItemMixin {
	@WrapOperation(method = "use", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/ItemStack;consume(ILnet/minecraft/world/entity/LivingEntity;)V"))
	private void mayhem$save(ItemStack stack, int amount, LivingEntity user, Operation<Void> original) {
		if (!Alchemy.save(user)) {
			original.call(stack, amount, user);
		}
	}
}
