package com.mayhem.loot;

import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;

/** 전리품 항목(LootPoolEntry)이 내는 아이템. 아이템 항목이 아니면 null. LootEntryWeightMixin이 구현한다. */
public interface LootEntryItem {
	Holder<Item> mayhem$item();
}
