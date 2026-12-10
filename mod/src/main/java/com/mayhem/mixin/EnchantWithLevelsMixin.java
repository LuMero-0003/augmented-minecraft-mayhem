package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mayhem.loot.ChestLootBonus;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.EnchantWithLevelsFunction;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 상자 전리품 행운: enchant_with_levels의 레벨을 확률적으로 한 번 더 굴려 높은 쪽(바닐라 범위 안). */
@Mixin(EnchantWithLevelsFunction.class)
public abstract class EnchantWithLevelsMixin {
	@WrapOperation(method = "run", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/storage/loot/providers/number/ints/ContextIntProvider;getInt(Lnet/minecraft/world/level/storage/loot/LootContext;)I"))
	private int mayhem$luckyLevels(ContextIntProvider provider, LootContext context, Operation<Integer> original) {
		int first = original.call(provider, context);
		return ChestLootBonus.bestOf(first, () -> original.call(provider, context), context.getRandom());
	}
}
