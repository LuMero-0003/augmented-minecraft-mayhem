package com.mayhem.test;

import com.mayhem.alchemy.Alchemy;
import com.mayhem.alchemy.ImbuedGear;
import com.mayhem.augment.AugmentService;
import com.mayhem.combat.Archery;
import com.mayhem.farm.Appetite;
import com.mayhem.farm.FarmerSkills;
import com.mayhem.game.GameState;
import com.mayhem.gear.Blacksmith;
import com.mayhem.item.ModItems;
import com.mayhem.mixin.AbstractArrowAccessor;
import com.mayhem.pet.TamerBonus;
import com.mayhem.stealth.Assassin;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** 궁수·암살자·연금술사·대장장이 시너지와 농부·조련사·상인 신규 증강. */
public class ArcheryCraftGameTests {
	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("mayhem", path);
	}

	private static AbstractArrow shoot(GameTestHelper helper, ServerPlayer player, ItemStack weapon) {
		AbstractArrow arrow = ((ArrowItem) Items.ARROW).createArrow(helper.getLevel(), new ItemStack(Items.ARROW), player, weapon);
		arrow.shootFromRotation(player, 0, 0, 0, 3, 0);
		helper.getLevel().addFreshEntity(arrow);
		Archery.onShot(player, arrow);
		return arrow;
	}

	@GameTest
	public void longShotScalesArrow(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("long_shot"), 1);
		ItemStack bow = new ItemStack(Items.BOW);
		check(helper, Math.abs(Archery.drawScale(player, bow) - 1.5) < 1e-6, "draw time x1.5");
		AbstractArrow arrow = shoot(helper, player, bow);
		check(helper, Math.abs(Archery.gravityScale(arrow) - 0.7) < 1e-4, "gravity 0.7: " + Archery.gravityScale(arrow));
		check(helper, Math.abs(((AbstractArrowAccessor) arrow).mayhem$baseDamage() - 2.5) < 1e-6, "damage 2 x1.25");
		check(helper, Math.abs(arrow.getDeltaMovement().length() - 4.5) < 0.01, "speed 3 x1.5: " + arrow.getDeltaMovement().length());
		// 쇠뇌에는 쇠뇌수 없이는 적용되지 않는다
		check(helper, Archery.drawScale(player, new ItemStack(Items.CROSSBOW)) == 1, "crossbow untouched");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void splitAndInfiniteArrows(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("split_arrow"), 1);
		AugmentService.giveAugment(player, id("infinity_two"), 1);
		AABB area = new AABB(player.blockPosition()).inflate(8);
		int before = helper.getLevel().getEntitiesOfClass(AbstractArrow.class, area).size();
		shoot(helper, player, new ItemStack(Items.BOW));
		int after = helper.getLevel().getEntitiesOfClass(AbstractArrow.class, area).size();
		check(helper, after - before == 2, "split adds one arrow: " + (after - before));
		check(helper, Archery.infinite(player, new ItemStack(Items.BOW)), "bow infinite");
		check(helper, !Archery.infinite(player, new ItemStack(Items.CROSSBOW)), "crossbow needs crossbowman");
		AugmentService.giveAugment(player, id("crossbowman"), 1);
		check(helper, Archery.infinite(player, new ItemStack(Items.CROSSBOW)), "crossbowman extends to crossbow");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void ricochetReflectsArrow(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("ricochet_arrow"), 1);
		AbstractArrow arrow = shoot(helper, player, new ItemStack(Items.BOW));
		Vec3 before = arrow.getDeltaMovement();
		BlockHitResult hit = new BlockHitResult(arrow.position(), Direction.NORTH, arrow.blockPosition(), false);
		check(helper, Archery.bounce(arrow, hit), "first bounce");
		check(helper, Math.abs(arrow.getDeltaMovement().z + before.z) < 1e-6
				&& Math.abs(arrow.getDeltaMovement().length() - before.length()) < 1e-6, "z reversed, speed kept");
		check(helper, Archery.bounce(arrow, hit), "second bounce");
		check(helper, !Archery.bounce(arrow, hit), "only 2 bounces");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void frostArrowSlows(GameTestHelper helper) {
		start(helper);
		var pig = helper.spawn(EntityTypes.PIG, new BlockPos(2, 2, 2));
		Archery.freeze(pig, 80);
		check(helper, pig.getTicksFrozen() > 0, "frozen " + pig.getTicksFrozen() + " canFreeze " + pig.canFreeze());
		helper.succeed();
	}

	@GameTest
	public void appetiteScalesHunger(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		check(helper, Appetite.scale(player, 1F) == 1F, "vanilla hunger");
		AugmentService.giveAugment(player, id("light_eater"), 1);
		check(helper, Math.abs(Appetite.scale(player, 1F) - 0.5F) < 1e-6, "light eater halves hunger");
		AugmentService.giveAugment(player, id("glutton"), 1);
		check(helper, Math.abs(Appetite.scale(player, 1F) - 1.5F) < 1e-6, "glutton +100%");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void assassinStealthAndPierce(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("muffled_steps"), 1);
		AugmentService.giveAugment(player, id("armor_shred"), 1);
		check(helper, Math.abs(Assassin.visibility(player) - 0.7) < 1e-6, "detection -30%");
		check(helper, Assassin.armorPierce(player.damageSources().playerAttack(player)) == 2, "ignore 2 armor");
		// 등 뒤 공격 ×1.5 (암살자 3단계 속성)
		boost(player, Assassin.BACKSTAB, 1);
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(2, 2, 2));
		zombie.setYHeadRot(0);
		zombie.setYRot(0);
		player.snapTo(zombie.position().add(0, 0, -1.5));
		check(helper, Assassin.backstabs(player, zombie), "behind = sure crit");
		player.snapTo(zombie.position().add(0, 0, 1.5));
		check(helper, !Assassin.backstabs(player, zombie), "front = no backstab");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void alchemyDurationAndBrewing(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		boost(player, Alchemy.DURATION, 0.5);
		ServerPlayer previous = Alchemy.push(player);
		MobEffectInstance modified;
		try {
			modified = Alchemy.modify(player, new MobEffectInstance(MobEffects.SPEED, 200));
		} finally {
			Alchemy.pop(previous);
		}
		check(helper, modified.getDuration() == 300, "duration +50%: " + modified.getDuration());
		ItemStack water = PotionContents.createItemStack(Items.POTION, Potions.WATER);
		ItemStack awkward = Alchemy.brew(helper.getLevel(), water, new ItemStack(Items.NETHER_WART)).orElse(ItemStack.EMPTY);
		check(helper, awkward.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(Potions.AWKWARD), "awkward");
		check(helper, Alchemy.grade(PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS)) == 1
				&& Alchemy.grade(PotionContents.createItemStack(Items.POTION, Potions.STRONG_SWIFTNESS)) == 2
				&& Alchemy.grade(awkward) == 0, "grades");
		helper.succeed();
	}

	@GameTest
	public void potionInfusion(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		ItemStack sword = new ItemStack(Items.IRON_SWORD);
		ItemStack poison = PotionContents.createItemStack(Items.POTION, Potions.POISON);
		check(helper, ImbuedGear.combine(player, sword, poison).isEmpty(), "needs augment");
		AugmentService.giveAugment(player, id("potion_infusion"), 1);
		ItemStack imbued = ImbuedGear.combine(player, sword, poison);
		check(helper, imbued.has(ModItems.IMBUED_POTION), "sword infused");
		player.setItemSlot(EquipmentSlot.MAINHAND, imbued);
		// 좀비(언데드)는 독에 면역이라 돼지로 확인
		var pig = helper.spawn(EntityTypes.PIG, new BlockPos(2, 2, 2));
		ImbuedGear.onHit(player, pig);
		check(helper, pig.hasEffect(MobEffects.POISON), "poison on hit");
		ItemStack chest = ImbuedGear.combine(player, new ItemStack(Items.IRON_CHESTPLATE),
				PotionContents.createItemStack(Items.POTION, Potions.REGENERATION));
		check(helper, ImbuedGear.combine(player, new ItemStack(Items.IRON_CHESTPLATE), poison).isEmpty(),
				"harmful-only potion not on armor");
		player.setItemSlot(EquipmentSlot.CHEST, chest);
		ImbuedGear.applyWorn(player);
		check(helper, player.hasEffect(MobEffects.REGENERATION), "worn armor gives regeneration");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void blacksmithRepairAndDiscount(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
		pick.setDamageValue(pick.getMaxDamage() - 10);
		check(helper, Blacksmith.anvilCost(player, pick, new ItemStack(Items.DIAMOND), 10) == 10, "no discount");
		boost(player, Blacksmith.REPAIR_DISCOUNT, 0.5);
		check(helper, Blacksmith.anvilCost(player, pick, new ItemStack(Items.DIAMOND), 10) == 5, "repair -50%");
		boost(player, Blacksmith.DURABILITY_SAVING, 0.95);
		int saved = 0;
		for (int i = 0; i < 20; i++) {
			saved += 10 - Blacksmith.saveDurability(10, player, player.getRandom());
		}
		check(helper, saved > 150, "durability mostly saved: " + saved);
		boost(player, Blacksmith.AUTO_REPAIR, 1);
		player.setItemSlot(EquipmentSlot.MAINHAND, pick);
		player.getInventory().add(new ItemStack(Items.DIAMOND, 2));
		check(helper, Blacksmith.autoRepair(player) == 1, "repaired one slot");
		check(helper, player.getMainHandItem().getDamageValue() < pick.getMaxDamage() - 10 - 300, "repaired a quarter");
		check(helper, count(player, Items.DIAMOND) == 1, "used one diamond");
		check(helper, new ItemStack(ModItems.STEEL_SWORD).getMaxDamage() == 2342, "steel durability 1.5x diamond");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void forgeAndPouchGrantItems(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("portable_forge"), 1);
		AugmentService.giveAugment(player, id("material_pouch"), 1);
		check(helper, count(player, ModItems.PORTABLE_FORGE) == 1, "portable forge");
		check(helper, count(player, Items.IRON_INGOT) == 32 && count(player, Items.OAK_LOG) == 16
				&& count(player, Items.COBBLESTONE) == 64, "material pouch");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void farmerTwerkAndHarvest(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		BlockPos crop = new BlockPos(1, 1, 2);
		helper.setBlock(crop, Blocks.FARMLAND);
		helper.setBlock(crop.above(), Blocks.WHEAT);
		boost(player, FarmerSkills.TWERK, 1);
		int grown = FarmerSkills.twerk(player);
		int age = helper.getBlockState(crop.above()).getValue(CropBlock.AGE);
		check(helper, grown > 0 && age > 0, "twerk bonemealed wheat: grown " + grown + " age " + age);
		boost(player, FarmerSkills.HARVEST_XP, 1);
		AABB area = new AABB(helper.absolutePos(crop)).inflate(2);
		int orbs = helper.getLevel().getEntitiesOfClass(ExperienceOrb.class, area).size();
		var wheat = Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7);
		int xpBefore = AugmentService.data(player).xp();
		check(helper, FarmerSkills.harvest(helper.getLevel(), player, helper.absolutePos(crop), wheat), "augment xp at 100%");
		check(helper, helper.getLevel().getEntitiesOfClass(ExperienceOrb.class, area).size() > orbs, "xp orb");
		check(helper, AugmentService.data(player).xp() > xpBefore, "augment xp added");
		check(helper, !FarmerSkills.harvest(helper.getLevel(), player, helper.absolutePos(crop),
				Blocks.WHEAT.defaultBlockState()), "young crop gives nothing");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void tamedPetsKeepPeace(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		Wolf a = helper.spawn(EntityTypes.WOLF, new BlockPos(1, 2, 1));
		Wolf b = helper.spawn(EntityTypes.WOLF, new BlockPos(2, 2, 1));
		a.tame(player);
		b.tame(player);
		boost(player, TamerBonus.PEACE, 1);
		float health = b.getHealth();
		b.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(a), 4F);
		check(helper, b.getHealth() == health, "tamed wolves do not hurt each other");
		helper.succeed();
	}

	@GameTest
	public void hayCanBeSoldWithGrandFarmer(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		player.getInventory().add(new ItemStack(Items.HAY_BLOCK, 40));
		check(helper, com.mayhem.shop.ShopService.buy(player, id("sell_hay")) != AugmentService.Result.OK, "hidden without augment");
		AugmentService.giveAugment(player, id("grand_farmer"), 1);
		int fragments = AugmentService.data(player).fragments();
		check(helper, com.mayhem.shop.ShopService.buy(player, id("sell_hay")) == AugmentService.Result.OK, "sold");
		check(helper, AugmentService.data(player).fragments() == fragments + 1 && count(player, Items.HAY_BLOCK) == 8,
				"32 hay -> 1 fragment");
		check(helper, com.mayhem.shop.ShopService.buy(player, id("sell_hay")) == AugmentService.Result.NOT_ENOUGH_ITEMS,
				"not enough hay");
		AugmentService.clear(player);
		helper.succeed();
	}

	private static void boost(ServerPlayer player, Holder<Attribute> attribute, double amount) {
		player.getAttribute(attribute).addOrUpdateTransientModifier(
				new AttributeModifier(id("test_" + attribute.unwrapKey().orElseThrow().identifier().getPath()), amount,
						AttributeModifier.Operation.ADD_VALUE));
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

	@GameTest
	public void superheroLandingDives(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("superhero_landing"), 1);
		player.snapTo(helper.absoluteVec(new Vec3(1, 30, 1)));
		player.setOnGround(false);
		// 웅크리기를 미리 누른 채로 떨어져도 발동한다(관전 → 서바이벌 전환 재현)
		player.setLastClientInput(new net.minecraft.world.entity.player.Input(false, false, false, false, false, true, false));
		helper.runAfterDelay(2, () -> {
			double attr = com.mayhem.augment.ModAttributes.value(player, com.mayhem.augment.ModAttributes.SUPERHERO_LANDING);
			check(helper, player.getDeltaMovement().y < -2, "dive started: attr=" + attr + " vy=" + player.getDeltaMovement().y
					+ " onGround=" + player.onGround() + " playing=" + GameState.get(helper.getLevel().getServer()).isPlaying());
			AugmentService.clear(player);
			helper.succeed();
		});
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
