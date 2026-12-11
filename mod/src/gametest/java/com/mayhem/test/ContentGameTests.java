package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.effect.TriggerEffect;
import com.mayhem.game.GameState;
import com.mayhem.item.ModItems;
import com.mayhem.mining.GrowingPickaxe;
import com.mayhem.skill.Skill;
import com.mayhem.skill.SkillService;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** memo 증강 1차: 곡괭이 업그레이드(성장하는 곡괭이), 시너지 단계의 조건형 효과. */
public class ContentGameTests {
	@GameTest
	public void pickaxeUpgradeGrowsToNetherite(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		AugmentService.giveAugment(player, Mayhem.id("pickaxe_upgrade"), 1);
		ItemStack granted = ItemStack.EMPTY;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (player.getInventory().getItem(i).is(Items.DIAMOND_PICKAXE)) {
				granted = player.getInventory().getItem(i);
			}
		}
		check(helper, granted.has(ModItems.GROWING_PICKAXE) && granted.has(DataComponents.UNBREAKABLE),
				"granted pickaxe is growing and unbreakable");
		player.setItemInHand(InteractionHand.MAIN_HAND, granted.copy());

		var enchantments = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		var efficiency = enchantments.getOrThrow(Enchantments.EFFICIENCY);
		var fortune = enchantments.getOrThrow(Enchantments.FORTUNE);
		for (int i = 0; i < GrowingPickaxe.DIAMOND_EFFICIENCY + GrowingPickaxe.DIAMOND_FORTUNE; i++) {
			check(helper, GrowingPickaxe.grow(player), "grow step " + i);
		}
		ItemStack upgraded = player.getMainHandItem();
		check(helper, upgraded.is(Items.NETHERITE_PICKAXE) && upgraded.has(ModItems.GROWING_PICKAXE)
				&& upgraded.has(DataComponents.UNBREAKABLE), "became netherite keeping components");
		check(helper, EnchantmentHelper.getItemEnchantmentLevel(efficiency, upgraded) == 5
				&& EnchantmentHelper.getItemEnchantmentLevel(fortune, upgraded) == 3, "enchantments kept");
		int more = (GrowingPickaxe.NETHERITE_EFFICIENCY - 5) + (GrowingPickaxe.NETHERITE_FORTUNE - 3);
		for (int i = 0; i < more; i++) {
			check(helper, GrowingPickaxe.grow(player), "netherite grow step " + i);
		}
		check(helper, !GrowingPickaxe.grow(player), "stops at caps");
		check(helper, EnchantmentHelper.getItemEnchantmentLevel(efficiency, player.getMainHandItem()) == 8
				&& EnchantmentHelper.getItemEnchantmentLevel(fortune, player.getMainHandItem()) == 6, "caps 8 / 6");

		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
		check(helper, !GrowingPickaxe.grow(player), "plain pickaxe never grows");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void synergyLevelTriggers(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
		// 광부 5개: 6단계(광석 → 다이아몬드) 미달성
		for (String id : new String[] {"steady_pick", "long_reach", "sea_blessing", "burning_pick", "fever_time"}) {
			AugmentService.giveAugment(player, Mayhem.id(id), 1);
		}
		mineOres(player, pos, 40);
		check(helper, diamonds(helper, pos) == 0, "miner x5: no diamond drops");
		AugmentService.giveAugment(player, Mayhem.id("pickaxe_upgrade"), 1);
		mineOres(player, pos, 200);
		int count = diamonds(helper, pos);
		check(helper, count > 0, "miner x6: ores drop diamonds (5%)");
		AugmentService.clear(player);
		helper.succeed();
	}

	private static void mineOres(ServerPlayer player, BlockPos pos, int times) {
		for (int i = 0; i < times; i++) {
			SkillService.fire(player, TriggerEffect.Event.MINE, Blocks.IRON_ORE.defaultBlockState(),
					new Skill.Context(player, 1, null, 0, null, pos, null));
		}
	}

	private static int diamonds(GameTestHelper helper, BlockPos pos) {
		return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2)).stream()
				.filter(e -> e.getItem().is(Items.DIAMOND)).mapToInt(e -> e.getItem().getCount()).sum();
	}

	private static void running(MinecraftServer server) {
		GameState state = GameState.get(server);
		state.reset();
		if (state.battleRoyale()) {
			state.setBattleRoyale(false);
		}
		state.start();
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
