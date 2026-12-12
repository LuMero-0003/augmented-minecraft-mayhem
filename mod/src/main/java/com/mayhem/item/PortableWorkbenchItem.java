package com.mayhem.item;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** 휴대용 작업대: 사용하면 블록 없이 3×3 제작 화면을 연다({@code ContainerLevelAccess.NULL}, 닫으면 재료는 돌려받음). */
public class PortableWorkbenchItem extends Item {
	public PortableWorkbenchItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!level.isClientSide()) {
			player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new CraftingMenu(id, inventory),
					Component.translatable("container.crafting")));
		}
		return InteractionResult.SUCCESS;
	}
}
