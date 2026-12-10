package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mayhem.loot.ChestLootBonus;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.SetItemDamageFunction;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 상자 전리품 행운: set_damage의 내구도 비율을 확률적으로 한 번 더 굴려 높은 쪽(바닐라 범위 안). */
@Mixin(SetItemDamageFunction.class)
public abstract class SetItemDamageMixin {
	@WrapOperation(method = "run", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/storage/loot/providers/number/floats/ContextFloatProvider;getFloat(Lnet/minecraft/world/level/storage/loot/LootContext;)F"))
	private float mayhem$luckyDurability(ContextFloatProvider provider, LootContext context, Operation<Float> original) {
		float first = original.call(provider, context);
		return ChestLootBonus.bestOf(first, () -> original.call(provider, context), context.getRandom());
	}
}
