package com.mayhem.item;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;

/** 블록 없는 모루 화면. 바닐라는 블록 위치가 있을 때만 닫으면서 넣은 아이템을 돌려주므로 직접 돌려준다. */
public class PortableAnvilMenu extends AnvilMenu {
	public PortableAnvilMenu(int id, Inventory inventory) {
		super(id, inventory);
	}

	@Override
	public void removed(Player player) {
		super.removed(player);
		clearContainer(player, inputSlots);
	}
}
