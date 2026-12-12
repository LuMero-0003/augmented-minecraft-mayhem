package com.mayhem.test;

import com.mayhem.augment.AugmentService;
import com.mayhem.augment.ItemGrants;
import com.mayhem.combat.Archery;
import com.mayhem.forge.PortableForge;
import com.mayhem.game.GameState;
import com.mayhem.game.PlayerReset;
import com.mayhem.item.BoundItems;
import com.mayhem.item.ModItems;
import com.mayhem.mining.GrowingPickaxe;
import com.mayhem.skill.FallGuard;
import com.mayhem.skill.SkillService;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.Unit;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.minecraft.world.phys.Vec3;

/** 2026-12-12 5인 멀티 테스트 피드백 수정 검증. */
public class PlaytestFixGameTests {
	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("mayhem", path);
	}

	private static ItemStack bound(ItemStack stack) {
		stack.set(ModItems.BOUND, Unit.INSTANCE);
		return stack;
	}

	@GameTest
	public void playerResetClearsEverything(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		player.getInventory().add(new ItemStack(Items.DIAMOND, 10));
		player.getEnderChestInventory().setItem(0, new ItemStack(Items.EMERALD));
		player.addEffect(new MobEffectInstance(MobEffects.SPEED, 600));
		player.setExperienceLevels(12);
		player.getFoodData().setFoodLevel(3);
		player.awardStat(Stats.JUMP, 5);
		AdvancementHolder root = helper.getLevel().getServer().getAdvancements().get(Identifier.withDefaultNamespace("story/root"));
		player.getAdvancements().getOrStartProgress(root).getRemainingCriteria()
				.forEach(criterion -> player.getAdvancements().award(root, criterion));
		check(helper, player.getAdvancements().getOrStartProgress(root).isDone(), "advancement awarded");
		PlayerReset.reset(player);
		check(helper, player.getInventory().isEmpty(), "inventory cleared");
		check(helper, player.getEnderChestInventory().isEmpty(), "ender chest cleared");
		check(helper, player.getActiveEffects().isEmpty(), "effects cleared");
		check(helper, player.experienceLevel == 0 && player.getFoodData().getFoodLevel() == 20, "xp and food reset");
		check(helper, player.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP)) == 0, "stats reset");
		check(helper, !player.getAdvancements().getOrStartProgress(root).isDone(), "advancement revoked");
		helper.succeed();
	}

	@GameTest
	public void boundItemsStayInPlayerInventory(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		SimpleContainer chest = new SimpleContainer(27);
		ChestMenu menu = ChestMenu.threeRows(1, player.getInventory(), chest);
		player.getInventory().setItem(0, bound(new ItemStack(ModItems.PORTABLE_FORGE)));
		player.getInventory().setItem(1, new ItemStack(Items.DIRT));
		int hotbar0 = 27 + 27; // 상자 27칸 + 인벤토리 27칸 뒤가 단축바
		menu.clicked(hotbar0, 0, ContainerInput.QUICK_MOVE, player);
		check(helper, chest.isEmpty(), "shift-click into chest blocked");
		menu.clicked(0, 0, ContainerInput.SWAP, player);
		check(helper, chest.isEmpty(), "hotbar swap into chest blocked");
		menu.clicked(hotbar0, 0, ContainerInput.PICKUP, player);
		check(helper, BoundItems.isBound(menu.getCarried()), "picked up");
		menu.clicked(0, 0, ContainerInput.PICKUP, player);
		menu.clicked(-999, 0, ContainerInput.PICKUP, player);
		check(helper, chest.isEmpty() && BoundItems.isBound(menu.getCarried()), "place in chest / drop outside blocked");
		menu.clicked(hotbar0, 0, ContainerInput.PICKUP, player);
		menu.clicked(hotbar0, 1, ContainerInput.THROW, player);
		check(helper, BoundItems.isBound(player.getInventory().getItem(0)), "throw blocked");
		menu.clicked(hotbar0 + 1, 0, ContainerInput.QUICK_MOVE, player);
		check(helper, chest.getItem(0).is(Items.DIRT), "normal items still move");
		check(helper, !BundleContents.canItemBeInBundle(player.getInventory().getItem(0)), "no bundles");
		helper.succeed();
	}

	@GameTest
	public void boundItemsSurviveDeath(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		player.getInventory().setItem(3, bound(new ItemStack(Items.ELYTRA)));
		player.getInventory().setItem(4, new ItemStack(Items.DIRT));
		BoundItems.stashOnDeath(player);
		check(helper, player.getInventory().getItem(3).isEmpty() && player.getInventory().getItem(4).is(Items.DIRT),
				"only bound items stashed");
		BoundItems.restore(player);
		check(helper, player.getInventory().countItem(Items.ELYTRA) == 1, "restored on respawn");
		check(helper, player.getAttachedOrElse(BoundItems.STASH, java.util.List.of()).isEmpty(), "stash emptied");
		helper.succeed();
	}

	@GameTest
	public void fullInventoryQueuesGrants(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		for (int i = 0; i < player.getInventory().getNonEquipmentItems().size(); i++) {
			player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
		}
		ItemGrants.give(player, new ItemStack(Items.IRON_INGOT, 10));
		check(helper, ItemGrants.pending(player).size() == 1, "queued, not dropped");
		ItemGrants.deliverPending(player);
		check(helper, ItemGrants.pending(player).size() == 1, "still waiting while full");
		player.getInventory().setItem(5, ItemStack.EMPTY);
		ItemGrants.deliverPending(player);
		check(helper, ItemGrants.pending(player).isEmpty() && player.getInventory().countItem(Items.IRON_INGOT) == 10,
				"delivered when a slot frees up");
		helper.succeed();
	}

	@GameTest
	public void lifestealWorksOnSkillDamage(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("vampiric_strike"), 1);
		player.setHealth(4);
		Pig pig = helper.spawn(EntityTypes.PIG, new BlockPos(2, 2, 2));
		SkillService.runGuarded(() -> pig.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 4)); // 치명타(×1.5)가 터져도 돼지(체력 10)가 살아 있어야 피해 후 이벤트가 온다
		check(helper, player.getHealth() > 4, "lifesteal healed from skill damage: " + player.getHealth());
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void ownSkillsSparePetsAndPetKillsCreditOwner(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		var wolf = helper.spawn(EntityTypes.WOLF, new BlockPos(2, 2, 2));
		wolf.tame(player);
		float before = wolf.getHealth();
		// 주인의 증강 피해는 들어가지 않는다
		check(helper, !com.mayhem.combat.AugmentDamage.deal(player, wolf, helper.getLevel().damageSources().playerAttack(player), 4,
				false), "augment damage must not hurt own pet");
		check(helper, wolf.getHealth() == before, "pet health unchanged: " + wolf.getHealth());
		// 소환수·길들인 동물의 처치는 주인의 처치(증강 경험치)
		var zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(3, 2, 3));
		int xp = AugmentService.data(player).xp();
		net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.invoker()
				.afterKilledOtherEntity(helper.getLevel(), wolf, zombie, helper.getLevel().damageSources().mobAttack(wolf));
		zombie.discard();
		check(helper, AugmentService.data(player).xp() > xp, "pet kill gives owner augment xp");
		helper.succeed();
	}

	@GameTest
	public void dashBlocksFallDamageUntilLanding(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		var fall = helper.getLevel().damageSources().fall();
		check(helper, ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(player, fall, 6), "fall allowed normally");
		FallGuard.protect(player);
		check(helper, !ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(player, fall, 6), "fall blocked after dash");
		check(helper, ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(player,
				helper.getLevel().damageSources().magic(), 1), "other damage still allowed");
		helper.succeed();
	}

	@GameTest
	public void maxedGrowingPickaxeBecomesNetherite(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		ItemStack pickaxe = new ItemStack(Items.DIAMOND_PICKAXE);
		pickaxe.set(ModItems.GROWING_PICKAXE, Unit.INSTANCE);
		var enchantments = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		pickaxe.enchant(enchantments.getOrThrow(Enchantments.EFFICIENCY), 5);
		pickaxe.enchant(enchantments.getOrThrow(Enchantments.FORTUNE), 3);
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, pickaxe);
		check(helper, GrowingPickaxe.grow(player), "upgrade happened");
		ItemStack held = player.getMainHandItem();
		check(helper, held.is(Items.NETHERITE_PICKAXE) && held.has(ModItems.GROWING_PICKAXE)
				&& EnchantmentHelper.getItemEnchantmentLevel(enchantments.getOrThrow(Enchantments.EFFICIENCY), held) == 5,
				"netherite keeps marker and enchantments");
		helper.succeed();
	}

	@GameTest
	public void ricochetArrowIgnoresShooter(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AbstractArrow plain = ((ArrowItem) Items.ARROW).createArrow(helper.getLevel(), new ItemStack(Items.ARROW), player,
				new ItemStack(Items.BOW));
		check(helper, !Archery.ignoresOwner(plain, player), "plain arrow can hit owner");
		plain.setAttached(Archery.BOUNCES, 1);
		check(helper, Archery.ignoresOwner(plain, player), "ricochet arrow ignores owner");
		helper.succeed();
	}

	@GameTest
	public void forgeWheelSwitchesMode(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		ItemStack forge = new ItemStack(ModItems.PORTABLE_FORGE);
		forge.set(ModItems.FORGE_MODE, PortableForge.Mode.CHEST.ordinal());
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, forge);
		check(helper, !PortableForge.switchMode(player, true), "no forge screen open: ignored");
		PortableForge.open(player, PortableForge.Mode.CHEST);
		check(helper, PortableForge.switchMode(player, true), "switched");
		check(helper, player.containerMenu instanceof AnvilMenu
				&& player.getMainHandItem().get(ModItems.FORGE_MODE) == PortableForge.Mode.ANVIL.ordinal(), "next after chest = anvil");
		player.closeContainer();
		helper.succeed();
	}

	@GameTest(maxTicks = 300)
	public void forgeFurnaceMatchesBlastFurnace(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		BlockPos pos = new BlockPos(1, 1, 1);
		helper.setBlock(pos, Blocks.BLAST_FURNACE);
		BlastFurnaceBlockEntity real = (BlastFurnaceBlockEntity) helper.getBlockEntity(pos, BlastFurnaceBlockEntity.class);
		real.setItem(0, new ItemStack(Items.RAW_IRON, 8));
		real.setItem(1, new ItemStack(Items.COAL, 1));
		var furnace = PortableForge.data(player).furnace(0);
		furnace.items().setItem(0, new ItemStack(Items.RAW_IRON, 8));
		furnace.items().setItem(1, new ItemStack(Items.COAL, 1));
		helper.runAfterDelay(250, () -> {
			int vanilla = real.getItem(2).getCount();
			int forge = furnace.items().getItem(2).getCount();
			check(helper, vanilla > 0 && Math.abs(vanilla - forge) <= 1, "same speed as a blast furnace: vanilla " + vanilla
					+ ", forge " + forge);
			helper.succeed();
		});
	}

	private static net.minecraft.world.InteractionResult useOn(GameTestHelper helper, ServerPlayer player, BlockPos relative,
			ItemStack held) {
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held);
		BlockPos pos = helper.absolutePos(relative);
		var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false);
		return net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker()
				.interact(player, helper.getLevel(), net.minecraft.world.InteractionHand.MAIN_HAND, hit);
	}

	private static boolean holds(ItemStack stack, net.minecraft.core.Holder<net.minecraft.world.item.alchemy.Potion> potion) {
		var contents = stack.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
		return contents != null && contents.is(potion);
	}

	@GameTest
	public void cauldronSkipsAwkwardAndForgetsRefills(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("alchemist_cauldron"), 1);
		BlockPos rel = new BlockPos(2, 1, 2);
		BlockPos pos = helper.absolutePos(rel);
		var level = helper.getLevel();
		helper.setBlock(rel, Blocks.WATER_CAULDRON.defaultBlockState()
				.setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL, 3));
		var cauldrons = com.mayhem.alchemy.Alchemy.Cauldrons.get(level);
		// 물 + 설탕 = 신속(어색한 물약 생략)
		useOn(helper, player, rel, new ItemStack(Items.SUGAR));
		check(helper, holds(cauldrons.get(pos, 3), net.minecraft.world.item.alchemy.Potions.SWIFTNESS), "water + sugar = swiftness");
		// 떠 가면 물 1칸 소모, 기록은 남은 칸 수로
		useOn(helper, player, rel, new ItemStack(Items.GLASS_BOTTLE));
		check(helper, holds(player.getInventory().getItem(player.getInventory().findSlotMatchingItem(
				player.getInventory().getNonEquipmentItems().stream().filter(st -> st.is(Items.POTION)).findFirst()
						.orElse(ItemStack.EMPTY))), net.minecraft.world.item.alchemy.Potions.SWIFTNESS), "bottled swiftness");
		check(helper, cauldrons.get(pos, 2) != null, "record follows the lower water level");
		// 비 등으로 물이 다시 차면(칸 수가 바뀜) 예전 물약은 잊는다
		helper.setBlock(rel, Blocks.WATER_CAULDRON.defaultBlockState()
				.setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL, 3));
		check(helper, cauldrons.get(pos, 3) == null, "refilled water forgets the old potion");
		// 물에 바로 쓸 수 있는 재료는 바닐라대로
		useOn(helper, player, rel, new ItemStack(Items.FERMENTED_SPIDER_EYE));
		check(helper, holds(cauldrons.get(pos, 3), net.minecraft.world.item.alchemy.Potions.WEAKNESS), "water + spider eye = weakness");
		cauldrons.remove(pos);
		useOn(helper, player, rel, new ItemStack(Items.NETHER_WART));
		check(helper, holds(cauldrons.get(pos, 3), net.minecraft.world.item.alchemy.Potions.AWKWARD), "nether wart still makes awkward");
		// 가득 찬 가마솥을 양동이로 퍼 가면 잊는다
		useOn(helper, player, rel, new ItemStack(Items.BUCKET));
		check(helper, cauldrons.get(pos, 3) == null, "bucket pickup forgets the potion");
		AugmentService.clear(player);
		helper.succeed();
	}

	private static ServerPlayer start(GameTestHelper helper) {
		GameState state = GameState.get(helper.getLevel().getServer());
		state.reset();
		if (state.battleRoyale()) {
			state.setBattleRoyale(false);
		}
		state.start();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.snapTo(helper.absoluteVec(new Vec3(1, 2, 1)));
		AugmentService.resetIfNewGame(player);
		return player;
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
