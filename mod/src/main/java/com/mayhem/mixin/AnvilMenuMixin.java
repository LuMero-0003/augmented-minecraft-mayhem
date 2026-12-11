package com.mayhem.mixin;

import com.mayhem.enchant.Enchanting;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.ItemCombinerMenuSlotDefinition;
import net.minecraft.world.inventory.MenuType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 마법부여사 3단계: 모루 결과 비용 할인(바닐라 계산이 끝난 뒤, 서버에서만). */
@Mixin(AnvilMenu.class)
public abstract class AnvilMenuMixin extends ItemCombinerMenu {
	@Shadow
	@Final
	private DataSlot cost;

	private AnvilMenuMixin(MenuType<?> type, int id, Inventory inventory, ContainerLevelAccess access,
			ItemCombinerMenuSlotDefinition slots) {
		super(type, id, inventory, access, slots);
	}

	@org.spongepowered.asm.mixin.Unique
	private int mayhem$levelBefore;

	@Inject(method = "onTake", at = @At("HEAD"))
	private void mayhem$beforeTake(net.minecraft.world.entity.player.Player taker, net.minecraft.world.item.ItemStack stack,
			CallbackInfo ci) {
		mayhem$levelBefore = taker.experienceLevel;
	}

	/** 경험치 페이백: 모루로 쓴 레벨만큼. */
	@Inject(method = "onTake", at = @At("RETURN"))
	private void mayhem$afterTake(net.minecraft.world.entity.player.Player taker, net.minecraft.world.item.ItemStack stack,
			CallbackInfo ci) {
		Enchanting.payback(taker, mayhem$levelBefore, taker.experienceLevel);
	}

	@Inject(method = "createResult", at = @At("RETURN"))
	private void mayhem$discount(CallbackInfo ci) {
		cost.set(Enchanting.anvilCost(player, cost.get()));
	}
}
