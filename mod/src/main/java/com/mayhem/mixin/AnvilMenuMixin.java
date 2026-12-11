package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mayhem.alchemy.ImbuedGear;
import com.mayhem.enchant.Enchanting;
import com.mayhem.forge.PortableForge;
import com.mayhem.gear.Blacksmith;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.ItemCombinerMenuSlotDefinition;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 모루: 비용 할인(수리 = 대장장이, 그 밖 = 마법부여사), 포션 합성 결과, 경험치 페이백,
 * 모루 손상 방지(대장장이 3단계)와 간이 대장간 모루 손상.
 */
@Mixin(AnvilMenu.class)
public abstract class AnvilMenuMixin extends ItemCombinerMenu {
	@Shadow
	@Final
	private DataSlot cost;
	@Shadow
	private int repairItemCountCost;

	private AnvilMenuMixin(MenuType<?> type, int id, Inventory inventory, ContainerLevelAccess access,
			ItemCombinerMenuSlotDefinition slots) {
		super(type, id, inventory, access, slots);
	}

	@Unique
	private int mayhem$levelBefore;

	@Inject(method = "onTake", at = @At("HEAD"))
	private void mayhem$beforeTake(Player taker, ItemStack stack, CallbackInfo ci) {
		mayhem$levelBefore = taker.experienceLevel;
	}

	/** 경험치 페이백: 모루로 쓴 레벨만큼. 간이 대장간 모루 손상 판정. */
	@Inject(method = "onTake", at = @At("RETURN"))
	private void mayhem$afterTake(Player taker, ItemStack stack, CallbackInfo ci) {
		Enchanting.payback(taker, mayhem$levelBefore, taker.experienceLevel);
		if (taker instanceof ServerPlayer serverPlayer) {
			PortableForge.afterAnvilUse((AnvilMenu) (Object) this, serverPlayer);
		}
	}

	/** 대장장이 3단계: 모루 블록 손상 판정을 크리에이티브처럼 건너뛴다. */
	@ModifyExpressionValue(method = "lambda$onTake$0", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Player;hasInfiniteMaterials()Z"))
	private static boolean mayhem$protectAnvil(boolean infinite, Player player, Level level, BlockPos pos) {
		return infinite || Blacksmith.protectsAnvil(player);
	}

	/** 포션 합성: 무기·방어구 + 물약이면 바닐라 대신 합성 결과 */
	@Inject(method = "createResult", at = @At("HEAD"), cancellable = true)
	private void mayhem$imbue(CallbackInfo ci) {
		ItemStack result = ImbuedGear.combine(player, inputSlots.getItem(0), inputSlots.getItem(1));
		if (!result.isEmpty()) {
			resultSlots.setItem(0, result);
			repairItemCountCost = 0;
			cost.set(ImbuedGear.COST);
			broadcastChanges();
			ci.cancel();
		}
	}

	@Inject(method = "createResult", at = @At("RETURN"))
	private void mayhem$discount(CallbackInfo ci) {
		if (!ImbuedGear.isImbue(player, inputSlots.getItem(0), inputSlots.getItem(1))) {
			cost.set(Blacksmith.anvilCost(player, inputSlots.getItem(0), inputSlots.getItem(1), cost.get()));
		}
	}
}
