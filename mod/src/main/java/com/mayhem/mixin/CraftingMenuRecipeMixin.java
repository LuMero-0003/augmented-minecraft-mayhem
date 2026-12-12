package com.mayhem.mixin;

import com.mayhem.engineer.Engineer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** 기술자 덫·지뢰는 해당 증강이 있는 플레이어만 제작 결과가 나온다(작업대·인벤토리 제작 칸 공통). */
@Mixin(CraftingMenu.class)
public abstract class CraftingMenuRecipeMixin {
	@ModifyVariable(method = "slotChangedCraftingGrid", ordinal = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/inventory/ResultContainer;setItem(ILnet/minecraft/world/item/ItemStack;)V"))
	private static ItemStack mayhem$restrictDevices(ItemStack result, AbstractContainerMenu menu, ServerLevel level, Player player,
			CraftingContainer grid, ResultContainer resultContainer, RecipeHolder<CraftingRecipe> recipe) {
		return Engineer.canCraft(player, result) ? result : ItemStack.EMPTY;
	}
}