package com.mayhem.item;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * 블록 없는 3×3 제작 화면(휴대용 작업대). 바닐라 {@link CraftingMenu}는 결과 계산과 닫을 때 재료 돌려주기를
 * 블록 위치가 있을 때만 해서({@code ContainerLevelAccess.execute}) 블록 없이 열면 결과가 나오지 않고 재료가 사라졌다(2026-12-14).
 */
public class PortableCraftingMenu extends CraftingMenu {
	private final Player owner;
	private boolean placing;

	public PortableCraftingMenu(int id, Inventory inventory) {
		super(id, inventory);
		this.owner = inventory.player;
	}

	@Override
	public void slotsChanged(Container container) {
		if (!placing && owner.level() instanceof ServerLevel level) {
			slotChangedCraftingGrid(this, level, owner, craftSlots, resultSlots, null);
		}
	}

	@Override
	public void beginPlacingRecipe() {
		placing = true;
		super.beginPlacingRecipe();
	}

	@Override
	public void finishPlacingRecipe(ServerLevel level, RecipeHolder<CraftingRecipe> recipe) {
		placing = false;
		super.finishPlacingRecipe(level, recipe);
	}

	@Override
	public void removed(Player player) {
		super.removed(player);
		clearContainer(player, craftSlots);
	}
}
