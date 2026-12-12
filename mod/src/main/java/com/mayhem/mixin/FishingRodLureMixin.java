package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mayhem.augment.ModAttributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.FishingRodItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 강태공: 바닐라 미끼 인챈트처럼 입질 시간 감소(초)에 mayhem:fishing_lure를 더한다. */
@Mixin(FishingRodItem.class)
public abstract class FishingRodLureMixin {
	@ModifyExpressionValue(method = "use", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;getFishingTimeReduction(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/Entity;)F"))
	private float mayhem$lure(float seconds, @Local(argsOnly = true) Player player) {
		return seconds + (float) ModAttributes.value(player, ModAttributes.FISHING_LURE);
	}
}
