package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.loot.ChestLootBonus;
import java.util.function.ToDoubleFunction;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

public class LootGameTests {
	private static final long SEED = 12345L;
	private static final int SAMPLES = 400;

	@GameTest
	public void chestLootLuckAddsRolls(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		check(helper, player.getAttributes().hasAttribute(ChestLootBonus.ATTRIBUTE), "player has chest loot luck attribute");
		check(helper, player.getAttributeValue(ChestLootBonus.ATTRIBUTE) == 0.0, "default luck 0");

		int base = items(helper, new BlockPos(1, 1, 1), player);
		int byHopper = items(helper, new BlockPos(3, 1, 1), null);
		check(helper, base == byHopper, "no luck: same as vanilla (" + base + " vs " + byHopper + ")");

		player.getAttribute(ChestLootBonus.ATTRIBUTE).setBaseValue(5.0);
		check(helper, player.getAttributeValue(ChestLootBonus.ATTRIBUTE) == ChestLootBonus.MAX_LUCK, "luck capped at 3");
		int boosted = items(helper, new BlockPos(5, 1, 1), player);
		Mayhem.LOGGER.info("Chest loot quantity test: {} items -> {} (luck 3)", base, boosted);
		check(helper, boosted > base, "luck 3 adds extra rolls (" + base + " -> " + boosted + ")");

		// 개수: 기대 0.5 × 행운. 행운 1이면 대략 절반만 1회 추가, 2면 정확히 1회
		RandomSource random = RandomSource.create(1);
		int extra = 0;
		for (int i = 0; i < 1000; i++) {
			extra += ChestLootBonus.extraRolls(1.0, random);
		}
		check(helper, extra > 400 && extra < 600, "luck 1 adds a roll about half the time: " + extra);
		check(helper, ChestLootBonus.extraRolls(2.0, random) == 1 && ChestLootBonus.extraRolls(0, random) == 0,
				"whole expectations are exact");
		helper.succeed();
	}

	@GameTest
	public void chestLootLuckRaisesRareItemsButNotExcluded(GameTestHelper helper) {
		var apple = BuiltInRegistries.ITEM.wrapAsHolder(Items.ENCHANTED_GOLDEN_APPLE);
		check(helper, ChestLootBonus.adjustWeight(20, null) == 20, "weights unchanged outside chest generation");
		int[] w = new int[3];
		ChestLootBonus.withLuck(3.0, () -> {
			w[0] = ChestLootBonus.adjustWeight(1, null);
			w[1] = ChestLootBonus.adjustWeight(25, null);
			w[2] = ChestLootBonus.adjustWeight(2, apple);
		});
		check(helper, w[1] / (double) w[0] < 25.0 && w[2] == 200, "flattened toward rare, excluded item only scaled: "
				+ w[0] + "/" + w[1] + "/" + w[2]);

		LootTable table = table(helper, "chests/desert_pyramid");
		LootParams params = params(helper);
		double diamonds = sample(table, params, 0, s -> s.is(Items.DIAMOND) ? s.getCount() : 0);
		double luckyDiamonds = sample(table, params, 1.5, s -> s.is(Items.DIAMOND) ? s.getCount() : 0);
		double apples = sample(table, params, 0, s -> s.is(Items.ENCHANTED_GOLDEN_APPLE) ? 1 : 0);
		double luckyApples = sample(table, params, 1.5, s -> s.is(Items.ENCHANTED_GOLDEN_APPLE) ? 1 : 0);
		Mayhem.LOGGER.info("Chest loot rarity test (luck 1.5, {} chests): diamonds {} -> {}, enchanted golden apples {} -> {}",
				SAMPLES, diamonds, luckyDiamonds, apples, luckyApples);
		check(helper, luckyDiamonds > diamonds * 1.2, "rare items increase: " + diamonds + " -> " + luckyDiamonds);
		check(helper, luckyApples <= apples * 1.2 + 2 && luckyApples >= apples * 0.5,
				"excluded items stay near vanilla: " + apples + " -> " + luckyApples);
		helper.succeed();
	}

	@GameTest
	public void chestLootLuckRaisesEnchantsAndDurabilityWithinVanilla(GameTestHelper helper) {
		LootParams params = params(helper);
		// 엔드 시티: enchant_with_levels 20~39
		LootTable endCity = table(helper, "chests/end_city_treasure");
		ToDoubleFunction<ItemStack> enchantLevels = s -> s.isDamageableItem()
				? s.getEnchantments().entrySet().stream().mapToInt(e -> e.getIntValue()).sum() : 0;
		double levels = sample(endCity, params, 0, enchantLevels);
		double luckyLevels = sample(endCity, params, 3, enchantLevels);
		// 보루: enchant_randomly + set_damage 0.8~1.0
		LootTable bastion = table(helper, "chests/bastion_treasure");
		ToDoubleFunction<ItemStack> durability = s -> s.isDamageableItem()
				? 1.0 - s.getDamageValue() / (double) s.getMaxDamage() : 0;
		ToDoubleFunction<ItemStack> damageable = s -> s.isDamageableItem() ? 1 : 0;
		double avgDurability = sample(bastion, params, 0, durability) / sample(bastion, params, 0, damageable);
		double luckyDurability = sample(bastion, params, 3, durability) / sample(bastion, params, 3, damageable);
		// 바닐라 최대치 초과 없음: 모든 인챈트 레벨 ≤ 그 인챈트 최대 레벨, 내구도 ≤ 100%
		boolean[] withinVanilla = {true};
		ChestLootBonus.withLuck(3, () -> {
			for (long seed = 0; seed < SAMPLES; seed++) {
				for (LootTable t : new LootTable[] {endCity, bastion}) {
					for (ItemStack stack : t.getRandomItems(params, seed)) {
						stack.getEnchantments().entrySet().forEach(e -> {
							if (e.getIntValue() > e.getKey().value().getMaxLevel()) {
								withinVanilla[0] = false;
							}
						});
						if (stack.isDamageableItem() && stack.getDamageValue() < 0) {
							withinVanilla[0] = false;
						}
					}
				}
			}
		});
		Mayhem.LOGGER.info("Chest loot quality test (luck 3): end city enchant levels {} -> {}, bastion durability {} -> {}",
				levels, luckyLevels, avgDurability, luckyDurability);
		check(helper, luckyLevels > levels, "enchant levels rise: " + levels + " -> " + luckyLevels);
		check(helper, luckyDurability > avgDurability && luckyDurability <= 1.0,
				"durability rises within vanilla: " + avgDurability + " -> " + luckyDurability);
		check(helper, withinVanilla[0], "no enchant level above its max");
		helper.succeed();
	}

	private static LootTable table(GameTestHelper helper, String path) {
		return helper.getLevel().getServer().reloadableRegistries().getLootTable(
				ResourceKey.create(Registries.LOOT_TABLE, Identifier.withDefaultNamespace(path)));
	}

	private static LootParams params(GameTestHelper helper) {
		return new LootParams.Builder(helper.getLevel())
				.withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO)))
				.create(LootContextParamSets.CHEST);
	}

	/** 같은 시드 SAMPLES개(한 번씩 굴림)에 대해 luck을 켠 채 value 합계. 추가 굴림은 포함하지 않는다. */
	private static double sample(LootTable table, LootParams params, double luck, ToDoubleFunction<ItemStack> value) {
		double[] total = new double[1];
		ChestLootBonus.withLuck(luck, () -> {
			for (long seed = 0; seed < SAMPLES; seed++) {
				for (ItemStack stack : table.getRandomItems(params, seed)) {
					total[0] += value.applyAsDouble(stack);
				}
			}
		});
		return total[0];
	}

	/** 같은 테이블·시드 상자를 만들고 player(null이면 호퍼처럼)로 처음 열었을 때 들어간 아이템 수. */
	private static int items(GameTestHelper helper, BlockPos pos, Player player) {
		helper.setBlock(pos, Blocks.CHEST);
		ChestBlockEntity chest = (ChestBlockEntity) helper.getBlockEntity(pos, ChestBlockEntity.class);
		chest.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.withDefaultNamespace("chests/desert_pyramid")), SEED);
		chest.unpackLootTable(player);
		int count = 0;
		for (int i = 0; i < chest.getContainerSize(); i++) {
			count += chest.getItem(i).getCount();
		}
		return count;
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
