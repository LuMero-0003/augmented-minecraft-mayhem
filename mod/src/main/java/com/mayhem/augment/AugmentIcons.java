package com.mayhem.augment;

import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 증강 JSON {@code icon}을 그릴 아이템 스택으로 바꾼다. 아이템 id면 그 아이템, 아니면 아이템 모델 id로 본다
 * (전용 아이콘: {@code assets/mayhem/items/augment_icon/<이름>.json}, JSON에는 {@code "mayhem:augment_icon/<이름>"}).
 */
public final class AugmentIcons {
	private AugmentIcons() {
	}

	public static ItemStack stack(Identifier icon) {
		Optional<net.minecraft.world.item.Item> item = BuiltInRegistries.ITEM.getOptional(icon);
		if (item.isPresent()) {
			return new ItemStack(item.get());
		}
		ItemStack stack = new ItemStack(Items.PAPER);
		stack.set(DataComponents.ITEM_MODEL, icon);
		return stack;
	}

	public static ItemStack stack(Optional<Identifier> icon) {
		return icon.map(AugmentIcons::stack).orElse(ItemStack.EMPTY);
	}
}
