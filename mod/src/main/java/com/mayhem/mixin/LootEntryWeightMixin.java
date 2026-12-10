package com.mayhem.mixin;

import com.mayhem.loot.ChestLootBonus;
import com.mayhem.loot.LootEntryItem;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.entries.UniformContainerBase;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 상자 전리품 행운의 등장 확률 보정: 생성 중일 때만 항목 가중치를 바꾼다(ChestLootBonus.adjustWeight). */
@Mixin(targets = "net.minecraft.world.level.storage.loot.entries.UniformContainerBase$EntryBase")
public abstract class LootEntryWeightMixin implements LootEntryItem {
	@Shadow
	@Final
	UniformContainerBase this$0;

	@Override
	public Holder<Item> mayhem$item() {
		return this$0 instanceof LootItem lootItem ? ((LootItemAccessor) lootItem).mayhem$item() : null;
	}

	@Inject(method = "getWeight", at = @At("RETURN"), cancellable = true)
	private void mayhem$chestLootQuality(float luck, CallbackInfoReturnable<Integer> cir) {
		if (ChestLootBonus.activeLuck() <= 0) {
			return;
		}
		int adjusted = ChestLootBonus.adjustWeight(cir.getReturnValueI(), mayhem$item());
		if (adjusted != cir.getReturnValueI()) {
			cir.setReturnValue(adjusted);
		}
	}
}
