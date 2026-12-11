package com.mayhem.test;

import com.mayhem.augment.AugmentOffer;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.AugmentTier;
import com.mayhem.augment.EmeraldUnlocks;
import com.mayhem.enchant.Enchanting;
import com.mayhem.farm.CropGrowth;
import com.mayhem.game.GameState;
import com.mayhem.gear.LowTierBoost;
import com.mayhem.item.ModItems;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** 마법부여사 신규 증강(강화 선물상자·특별팩·경험치 페이백·쓰레기를 보물로)과 농부 시너지(작물 성장). */
public class EnchantFarmGameTests {
	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("mayhem", path);
	}

	@GameTest
	public void giftBoxGrantsAnvilAndBooks(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("enchant_gift_box"), 1);
		check(helper, count(player, ModItems.PORTABLE_ANVIL) == 1, "portable anvil");
		check(helper, count(player, Items.EXPERIENCE_BOTTLE) == 64, "xp bottles");
		check(helper, count(player, Items.ENCHANTED_BOOK) == 8, "8 books: " + count(player, Items.ENCHANTED_BOOK));
		var enchantments = helper.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
		int sharpness = 0;
		int unbreaking = 0;
		for (ItemStack stack : player.getInventory()) {
			var stored = stack.get(DataComponents.STORED_ENCHANTMENTS);
			if (stored != null) {
				sharpness = Math.max(sharpness, stored.getLevel(enchantments.getOrThrow(Enchantments.SHARPNESS)));
				if (stored.getLevel(enchantments.getOrThrow(Enchantments.UNBREAKING)) == 3) {
					unbreaking += stack.getCount();
				}
			}
		}
		check(helper, sharpness == 5 && unbreaking == 3, "sharpness V and 3 unbreaking III: " + sharpness + "/" + unbreaking);
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void starterPackGrantsTableKit(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("enchanting_starter_pack"), 1);
		check(helper, count(player, Items.ENCHANTING_TABLE) == 1 && count(player, Items.LAPIS_LAZULI) == 64
				&& count(player, Items.EXPERIENCE_BOTTLE) == 64 && count(player, Items.BOOKSHELF) == 15, "starter kit");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void xpPaybackDropsHalf(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("xp_payback"), 1);
		AABB area = player.getBoundingBox().inflate(1.5);
		int before = orbValue(helper, area);
		Enchanting.payback(player, 30, 27);
		int expected = (Enchanting.xpForLevel(27) + Enchanting.xpForLevel(28) + Enchanting.xpForLevel(29)) / 2;
		int dropped = orbValue(helper, area) - before;
		check(helper, dropped == expected, "dropped " + dropped + " expected " + expected);
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void trashToTreasureUnlocksAndBoosts(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		EmeraldUnlocks.tick(player);
		// 3번째 칸으로 철 검에 부여 → 통계 → 에메랄드 카드
		player.experienceLevel = 100;
		EnchantmentMenu menu = null;
		for (int i = 0; i < 10; i++) {
			menu = new EnchantmentMenu(0, player.getInventory(),
					ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(BlockPos.ZERO)));
			menu.getSlot(1).set(new ItemStack(Items.LAPIS_LAZULI, 64));
			menu.getSlot(0).set(new ItemStack(Items.IRON_SWORD));
			if (menu.costs[2] > 0) {
				break;
			}
			menu.removed(player);
			player.onEnchantmentPerformed(ItemStack.EMPTY, 0);
		}
		check(helper, menu.costs[2] > 0, "third option available");
		check(helper, menu.clickMenuButton(player, 2), "enchant third option");
		menu.removed(player);
		EmeraldUnlocks.tick(player);
		AugmentOffer offer = AugmentService.data(player).offer().orElse(null);
		check(helper, offer != null && offer.tier() == AugmentTier.EMERALD
				&& offer.slots().getFirst().augment().equals(id("trash_to_treasure")), "emerald card: " + offer);
		check(helper, AugmentService.pick(player, 0) == AugmentService.Result.OK, "pick");

		player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
		player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
		LowTierBoost.update(player);
		AttributeModifier damage = player.getAttribute(Attributes.ATTACK_DAMAGE).getModifier(id("low_tier_boost"));
		AttributeModifier armor = player.getAttribute(Attributes.ARMOR).getModifier(id("low_tier_boost"));
		check(helper, damage != null && damage.amount() > 0, "weapon boosted");
		check(helper, armor != null && Math.abs(armor.amount() - 3) < 1e-6, "iron chestplate 6 armor +3: " + armor);
		player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
		LowTierBoost.update(player);
		check(helper, player.getAttribute(Attributes.ATTACK_DAMAGE).getModifier(id("low_tier_boost")) == null,
				"diamond is not boosted");
		AugmentService.clear(player);
		LowTierBoost.update(player);
		helper.succeed();
	}

	@GameTest
	public void farmerGrowsCrops(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		// 네더 사마귀는 빛 조건이 없어 테스트 첫 tick(빛 계산 전)에도 판정이 일정하다
		BlockPos farmland = new BlockPos(1, 1, 1);
		helper.setBlock(farmland, Blocks.SOUL_SAND);
		helper.setBlock(farmland.above(), Blocks.NETHER_WART);
		check(helper, CropGrowth.grow(player, 1000) == 0, "no growth without attribute");
		player.getAttribute(CropGrowth.ATTRIBUTE).addOrUpdateTransientModifier(
				new AttributeModifier(id("test_growth"), 20, AttributeModifier.Operation.ADD_VALUE));
		// 배율 20 × 무작위 틱 속도 3 × 20000 tick / 4096 ≈ 293회 추가 틱 → 10% 확률 성장이 실패할 일은 사실상 없다
		int ticked = CropGrowth.grow(player, 20000);
		int age = helper.getBlockState(farmland.above()).getValue(net.minecraft.world.level.block.NetherWartBlock.AGE);
		player.getAttribute(CropGrowth.ATTRIBUTE).removeModifier(id("test_growth"));
		check(helper, age > 0, "nether wart grew: age " + age + ", random ticks " + ticked);
		AugmentService.clear(player);
		helper.succeed();
	}

	private static int orbValue(GameTestHelper helper, AABB area) {
		return helper.getLevel().getEntitiesOfClass(ExperienceOrb.class, area).stream().mapToInt(ExperienceOrb::getValue).sum();
	}

	private static int count(ServerPlayer player, Item item) {
		int total = 0;
		for (ItemStack stack : player.getInventory()) {
			if (stack.is(item)) {
				total += stack.getCount();
			}
		}
		return total;
	}

	private static ServerPlayer start(GameTestHelper helper) {
		GameState state = GameState.get(helper.getLevel().getServer());
		state.reset();
		if (state.battleRoyale()) {
			state.setBattleRoyale(false);
		}
		state.start();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.snapTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1, 2, 1)));
		AugmentService.resetIfNewGame(player);
		return player;
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
