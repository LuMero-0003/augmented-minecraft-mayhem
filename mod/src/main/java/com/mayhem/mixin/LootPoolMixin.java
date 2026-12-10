package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mayhem.loot.ChestLootBonus;
import com.mayhem.loot.LootEntryItem;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * 상자 전리품 행운: 제외 아이템이 들어 있는 풀이면, 굴리기 전에 다른 항목의 원래·평탄화 가중치 합을 구해
 * 제외 아이템이 바닐라 비율로 나오게 한다(ChestLootBonus.withPoolFactor). 그 외 풀은 그대로 둔다.
 */
@Mixin(LootPool.class)
public abstract class LootPoolMixin {
	@Shadow
	@Final
	private List<LootPoolEntryContainer> entries;

	@WrapMethod(method = "addRandomItem")
	private void mayhem$excludedFactor(Consumer<ItemStack> output, LootContext context, Operation<Void> original) {
		double luck = ChestLootBonus.activeLuck();
		if (luck <= 0 || entries.stream().noneMatch(e -> e instanceof LootItem item
				&& ChestLootBonus.isExcluded(((LootItemAccessor) item).mayhem$item()))) {
			original.call(output, context);
			return;
		}
		int[] sums = new int[2];
		ChestLootBonus.withLuck(0, () -> {
			for (LootPoolEntryContainer container : entries) {
				container.expand(context, entry -> {
					int raw = entry.getWeight(context.getLuck());
					boolean excluded = entry instanceof LootEntryItem item && ChestLootBonus.isExcluded(item.mayhem$item());
					if (raw > 0 && !excluded) {
						sums[0] += raw;
						sums[1] += ChestLootBonus.flatten(raw, luck);
					}
				});
			}
		});
		ChestLootBonus.withPoolFactor(sums[0], sums[1], () -> original.call(output, context));
	}
}
