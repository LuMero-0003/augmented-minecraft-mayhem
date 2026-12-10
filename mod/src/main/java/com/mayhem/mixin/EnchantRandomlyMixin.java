package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mayhem.loot.ChestLootBonus;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.storage.loot.functions.EnchantRandomlyFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 상자 전리품 행운: enchant_randomly의 인챈트 레벨을 확률적으로 한 번 더 굴려 높은 쪽(그 인챈트의 최대 레벨 이하). */
@Mixin(EnchantRandomlyFunction.class)
public abstract class EnchantRandomlyMixin {
	@WrapOperation(method = "enchantItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/util/Mth;nextInt(Lnet/minecraft/util/RandomSource;II)I"))
	private static int mayhem$luckyLevel(RandomSource random, int min, int max, Operation<Integer> original) {
		int first = original.call(random, min, max);
		return ChestLootBonus.bestOf(first, () -> original.call(random, min, max), random);
	}
}
