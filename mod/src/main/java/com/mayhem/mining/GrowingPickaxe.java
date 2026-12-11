package com.mayhem.mining;

import com.mayhem.Mayhem;
import com.mayhem.game.GamePhase;
import com.mayhem.game.GameState;
import com.mayhem.item.ModItems;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

/**
 * 성장하는 곡괭이(곡괭이 업그레이드 증강): 표식 컴포넌트 {@code mayhem:growing_pickaxe}가 있는 곡괭이로 광석을 캐면
 * {@link #GROW_CHANCE} 확률로 효율·행운 중 상한에 닿지 않은 것 하나가 1 오른다(서버, 진행 중에만).
 * 다이아 단계 상한 효율 5·행운 3, 둘 다 채우면 같은 컴포넌트를 유지한 채 네더라이트 곡괭이로 바뀌고 상한이 효율 8·행운 6이 된다.
 */
public final class GrowingPickaxe {
	/** 광석 1개당 성장 확률(임시) */
	public static final float GROW_CHANCE = 0.05F;
	public static final int DIAMOND_EFFICIENCY = 5;
	public static final int DIAMOND_FORTUNE = 3;
	public static final int NETHERITE_EFFICIENCY = 8;
	public static final int NETHERITE_FORTUNE = 6;

	private GrowingPickaxe() {
	}

	public static void register() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (player instanceof ServerPlayer serverPlayer && state.is(MiningBonus.ORES)
					&& GameState.get(serverPlayer.level().getServer()).phase() == GamePhase.RUNNING
					&& serverPlayer.getMainHandItem().has(ModItems.GROWING_PICKAXE)
					&& serverPlayer.getRandom().nextFloat() < GROW_CHANCE) {
				grow(serverPlayer);
			}
		});
	}

	/** 주 손의 성장하는 곡괭이를 한 단계 키운다. @return 성장했으면 true */
	public static boolean grow(ServerPlayer player) {
		ItemStack stack = player.getMainHandItem();
		if (!stack.has(ModItems.GROWING_PICKAXE)) {
			return false;
		}
		boolean netherite = stack.is(Items.NETHERITE_PICKAXE);
		Holder<Enchantment> efficiency = enchantment(player, Enchantments.EFFICIENCY);
		Holder<Enchantment> fortune = enchantment(player, Enchantments.FORTUNE);
		int eff = EnchantmentHelper.getItemEnchantmentLevel(efficiency, stack);
		int fort = EnchantmentHelper.getItemEnchantmentLevel(fortune, stack);
		List<Holder<Enchantment>> options = new ArrayList<>();
		if (eff < (netherite ? NETHERITE_EFFICIENCY : DIAMOND_EFFICIENCY)) {
			options.add(efficiency);
		}
		if (fort < (netherite ? NETHERITE_FORTUNE : DIAMOND_FORTUNE)) {
			options.add(fortune);
		}
		if (options.isEmpty()) {
			// 상한을 이미 채운 다이아 곡괭이(예: 이전 버전에서 모루로 붙인 경우)는 바로 네더라이트로
			return !netherite && upgrade(player, stack, efficiency, fortune);
		}
		Holder<Enchantment> chosen = options.get(player.getRandom().nextInt(options.size()));
		int next = (chosen == efficiency ? eff : fort) + 1;
		EnchantmentHelper.updateEnchantments(stack, mutable -> mutable.set(chosen, next));
		player.sendSystemMessage(Component.translatable("mayhem.pickaxe.grew",
				Enchantment.getFullname(chosen, next)), true);
		player.level().playSound(null, player.blockPosition(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.8F, 1.2F);
		if (!netherite) {
			upgrade(player, stack, efficiency, fortune);
		}
		return true;
	}

	/** 다이아 상한(효율 5·행운 3)을 채웠으면 컴포넌트를 유지한 채 네더라이트로 바꾼다. */
	private static boolean upgrade(ServerPlayer player, ItemStack stack, Holder<Enchantment> efficiency,
			Holder<Enchantment> fortune) {
		if (EnchantmentHelper.getItemEnchantmentLevel(efficiency, stack) >= DIAMOND_EFFICIENCY
				&& EnchantmentHelper.getItemEnchantmentLevel(fortune, stack) >= DIAMOND_FORTUNE) {
			player.setItemInHand(InteractionHand.MAIN_HAND, stack.transmuteCopy(Items.NETHERITE_PICKAXE));
			player.sendSystemMessage(Component.translatable("mayhem.pickaxe.upgraded"), true);
			player.level().playSound(null, player.blockPosition(), SoundEvents.SMITHING_TABLE_USE, SoundSource.PLAYERS, 1F, 1F);
			player.level().sendParticles(ParticleTypes.TOTEM_OF_UNDYING, player.getX(), player.getY() + 1, player.getZ(),
					30, 0.5, 0.5, 0.5, 0.1);
			Mayhem.LOGGER.info("{}'s growing pickaxe became netherite", player.getPlainTextName());
			return true;
		}
		return false;
	}

	private static Holder<Enchantment> enchantment(ServerPlayer player, ResourceKey<Enchantment> key) {
		return player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
	}
}
