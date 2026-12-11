package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mayhem.enchant.Enchanting;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 마법부여사 시너지(비용 할인·최적 부여)와 마법 해킹(전체 미리보기). 계산은 {@link Enchanting}. */
@Mixin(EnchantmentMenu.class)
public abstract class EnchantmentMenuMixin {
	@Shadow
	@Final
	public int[] costs;
	@Shadow
	@Final
	private Container enchantSlots;
	@Unique
	private Player mayhem$player;
	@Unique
	private int mayhem$levelBefore;

	@Shadow
	protected abstract List<EnchantmentInstance> getEnchantmentList(HolderGetter.Provider registries, ItemStack stack,
			int slot, int cost);

	@Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/inventory/ContainerLevelAccess;)V",
			at = @At("RETURN"))
	private void mayhem$capturePlayer(int containerId, Inventory inventory, ContainerLevelAccess access, CallbackInfo ci) {
		mayhem$player = inventory.player;
	}

	@Inject(method = "clickMenuButton", at = @At("HEAD"))
	private void mayhem$beforeEnchant(Player player, int buttonId, CallbackInfoReturnable<Boolean> cir) {
		mayhem$levelBefore = player.experienceLevel;
	}

	/** 부여 뒤: 경험치 페이백, 쓰레기를 보물로 획득 조건 통계. */
	@Inject(method = "clickMenuButton", at = @At("RETURN"))
	private void mayhem$afterEnchant(Player player, int buttonId, CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValueZ() || !(player instanceof ServerPlayer serverPlayer)) {
			return;
		}
		Enchanting.payback(player, mayhem$levelBefore, player.experienceLevel);
		ItemStack stack = enchantSlots.getItem(0);
		if (stack.isEnchanted()) {
			com.mayhem.gear.LowTierBoost.onEnchanted(serverPlayer, stack, buttonId);
		}
	}

	/** 바닐라: 소모 레벨·청금석 = 칸 번호 + 1(지역 변수 5). 요구 레벨 검사(costs)는 그대로 둔다. */
	@ModifyVariable(method = "clickMenuButton", at = @At("STORE"), index = 5)
	private int mayhem$discount(int cost, Player player, int buttonId) {
		return Enchanting.discountedCost(player, cost);
	}

	@WrapOperation(method = "getEnchantmentList", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;selectEnchantment(Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/item/ItemStack;ILjava/util/stream/Stream;)Ljava/util/List;"))
	private List<EnchantmentInstance> mayhem$optimal(RandomSource random, ItemStack stack, int level,
			Stream<Holder<Enchantment>> pool, Operation<List<EnchantmentInstance>> original) {
		if (mayhem$player == null || Enchanting.value(mayhem$player, Enchanting.OPTIMAL) <= 0) {
			return original.call(random, stack, level, pool);
		}
		List<Holder<Enchantment>> list = pool.toList();
		return Enchanting.optimal(() -> original.call(random, stack, level, list.stream()),
				filtered -> original.call(random, stack, level, filtered.stream()), list);
	}

	@Inject(method = "slotsChanged", at = @At("RETURN"))
	private void mayhem$reveal(Container container, CallbackInfo ci) {
		if (container != enchantSlots || !(mayhem$player instanceof ServerPlayer player)) {
			return;
		}
		ItemStack stack = enchantSlots.getItem(0);
		List<List<EnchantmentInstance>> slots = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			slots.add(stack.isEmpty() || costs[i] <= 0 ? List.of()
					: getEnchantmentList(player.level().registryAccess(), stack, i, costs[i]));
		}
		Enchanting.reveal(player, slots);
	}
}
