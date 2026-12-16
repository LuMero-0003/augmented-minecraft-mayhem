package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.alchemy.Alchemy;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.Conditions;
import com.mayhem.augment.ModAttributes;
import com.mayhem.combat.AxeThrow;
import com.mayhem.combat.ThrownAxe;
import com.mayhem.game.BattleRoyale;
import com.mayhem.game.BattleRoyaleSettings;
import com.mayhem.game.BattleRoyaleTestAccess;
import com.mayhem.game.GameState;
import com.mayhem.monster.MonsterFactionApply;
import com.mayhem.pet.Companions;
import com.mayhem.skill.Skill;
import com.mayhem.skill.SkillService;
import com.mayhem.skill.Skills;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.InsideBlockEffectType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** 2026-12-16 점검 2장: 효과가 없거나 일부만 작동하던 증강·시너지 */
public class EffectFixGameTests {
	/** 자연 회복 없이(허기 6 미만) 고기 애호가의 재생만으로 체력이 찬다 */
	@GameTest
	public void meatLoverHeals(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2.5);
		AugmentService.giveAugment(player, Mayhem.id("meat_lover"), 1);
		player.setHealth(10);
		player.getFoodData().setFoodLevel(1);
		new ItemStack(Items.COOKED_BEEF).finishUsingItem(helper.getLevel(), player);
		player.getFoodData().setFoodLevel(6);
		player.getFoodData().setSaturation(0);
		// 모의 플레이어는 접속 tick이 없어 직접 돌린다
		for (int i = 0; i < 110; i++) {
			player.doTick();
		}
		check(helper, player.getHealth() >= 12, "healed " + player.getHealth());
		helper.succeed();
	}

	@GameTest
	public void respawnBonusOnNormalRespawn(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2.5);
		AugmentService.giveAugment(player, Mayhem.id("respawn_bonus"), 1);
		player.setHealth(0);
		player.connection.handleClientCommand(
				new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
		ServerPlayer revived = helper.getLevel().getServer().getPlayerList().getPlayer(player.getUUID());
		check(helper, revived != null && revived != player && revived.isAlive(), "respawned");
		check(helper, revived.hasEffect(MobEffects.RESISTANCE), "resistance after respawning");
		helper.succeed();
	}

	@GameTest
	public void golemGuardAttacksPlayers(GameTestHelper helper) {
		ServerPlayer owner = player(helper, 2.5);
		ServerPlayer enemy = player(helper, 5.5);
		IronGolem golem = (IronGolem) Companions.summon(owner, Companions.Kind.GOLEM_GUARD);
		boolean attacks = golem.canAttack(enemy);
		golem.discard();
		check(helper, attacks, "the guard can attack players");
		helper.succeed();
	}

	@GameTest
	public void ownSummonsGetNoFactionAugments(GameTestHelper helper) {
		ServerPlayer owner = player(helper, 2.5);
		Mob knight = Companions.summon(owner, Companions.Kind.SKELETON_KNIGHT);
		boolean eligible = MonsterFactionApply.eligible(knight);
		knight.discard();
		check(helper, !eligible, "a player's skeleton is not part of the monster faction");
		helper.succeed();
	}

	@GameTest
	public void grassIsSoil(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2.5);
		BlockPos below = player.blockPosition().below();
		for (var block : List.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.PODZOL, Blocks.FARMLAND)) {
			helper.getLevel().setBlockAndUpdate(below, block.defaultBlockState());
			player.setOnGround(true);
			check(helper, Conditions.onSoil(player), "soil: " + block);
		}
		helper.getLevel().setBlockAndUpdate(below, Blocks.STONE.defaultBlockState());
		check(helper, !Conditions.onSoil(player), "stone is not soil");
		helper.succeed();
	}

	/** 근접 직후의 자기 낙뢰는 무적 시간에 막히지 않고, 낙뢰 하나는 한 번만 맞는다 */
	@GameTest(maxTicks = 60)
	public void ownLightningIgnoresHitCooldown(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2.5);
		player.getAttribute(ModAttributes.LIGHTNING_IMMUNE).setBaseValue(1);
		var cow = helper.spawnWithNoFreeWill(EntityTypes.POLAR_BEAR, new BlockPos(3, 2, 6));
		cow.setRemainingFireTicks(0);
		cow.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 6);
		float before = cow.getHealth();
		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
		bolt.snapTo(cow.position());
		bolt.setCause(player);
		helper.getLevel().addFreshEntity(bolt);
		helper.runAfterDelay(5, () -> {
			float lost = before - cow.getHealth();
			helper.getLevel().getEntitiesOfClass(LightningBolt.class, cow.getBoundingBox().inflate(4)).forEach(LightningBolt::discard);
			check(helper, lost >= 4.9F && lost <= 7.1F, "one lightning hit " + lost);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60)
	public void boomerangHitsTheFirstTargetAgain(GameTestHelper helper) {
		ServerPlayer player = player(helper, 1.5);
		player.getAttribute(ModAttributes.BOOMERANG_AXE).setBaseValue(1);
		player.getAttribute(ModAttributes.CRIT_CHANCE).setBaseValue(0);
		var bear = helper.spawnWithNoFreeWill(EntityTypes.POLAR_BEAR, new BlockPos(3, 2, 6));
		ThrownAxe axe = new ThrownAxe(helper.getLevel(), player, new ItemStack(Items.DIAMOND_AXE), 5);
		axe.setPos(player.getX(), player.getY() + 0.8, player.getZ() + 1);
		axe.setDeltaMovement(new Vec3(0, 0, 1.2));
		helper.getLevel().addFreshEntity(axe);
		helper.runAfterDelay(25, () -> {
			float lost = bear.getMaxHealth() - bear.getHealth();
			check(helper, lost > 9.9F && lost < 10.1F, "hit on the way out and back " + lost);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60)
	public void offhandAxeUsesItsOwnDamage(GameTestHelper helper) {
		ServerPlayer player = player(helper, 1.5);
		player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIAMOND_AXE));
		var bear = helper.spawnWithNoFreeWill(EntityTypes.POLAR_BEAR, new BlockPos(3, 2, 4));
		player.setXRot(25);
		AxeThrow.throwAxe(player, InteractionHand.OFF_HAND);
		helper.runAfterDelay(15, () -> {
			helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(8)).forEach(ItemEntity::discard);
			float lost = bear.getMaxHealth() - bear.getHealth();
			check(helper, lost > 8, "diamond axe damage " + lost);
			helper.succeed();
		});
	}

	@GameTest
	public void alchemistIsImmuneToOwnHarming(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2.5);
		player.getAttribute(Alchemy.SELF_IMMUNE).setBaseValue(1);
		PotionContents.createItemStack(Items.POTION, Potions.HARMING).finishUsingItem(helper.getLevel(), player);
		check(helper, player.getHealth() == player.getMaxHealth(), "no damage from my own potion " + player.getHealth());
		PotionContents.createItemStack(Items.POTION, Potions.HEALING).finishUsingItem(helper.getLevel(), player);
		helper.succeed();
	}

	/** 상대 스킬 피해로 체력이 떨어져도 낮은 체력 조건이 발동한다 */
	@GameTest
	public void lowHealthTriggersOnSkillDamage(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2.5);
		AugmentService.giveAugment(player, Mayhem.id("second_wind"), 1);
		int effects = player.getActiveEffects().size();
		SkillService.runGuarded(() -> player.hurtServer(helper.getLevel(), player.damageSources().magic(), 18));
		check(helper, player.isAlive() && (player.getActiveEffects().size() > effects || player.getAbsorptionAmount() > 0),
				"second wind " + player.getHealth());
		helper.succeed();
	}

	@GameTest
	public void pyromancerExtendsTheFirstIgnition(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2.5);
		player.getAttribute(ModAttributes.FIRE_DURATION).setBaseValue(2);
		var cow = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(3, 2, 5));
		check(helper, Skills.get("ignite").run(new Skill.Context(player, 1, cow, 1)), "ignite");
		check(helper, cow.getRemainingFireTicks() == 100, "3 + 2 seconds " + cow.getRemainingFireTicks());
		helper.succeed();
	}

	@GameTest
	public void harvestHandCountsAsHarvest(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer player = player(helper, 2.5);
		player.getAttribute(ModAttributes.HARVEST_HAND).setBaseValue(1);
		player.getAttribute(ModAttributes.HARVEST_DOUBLE).setBaseValue(1);
		BlockPos crop = helper.absolutePos(new BlockPos(3, 2, 5));
		helper.getLevel().setBlockAndUpdate(crop.below(), Blocks.FARMLAND.defaultBlockState());
		helper.getLevel().setBlockAndUpdate(crop, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
		begin(server, List.of(player, player(helper, 2.5), player(helper, 2.5)));
		try {
			UseBlockCallback.EVENT.invoker().interact(player, helper.getLevel(), InteractionHand.MAIN_HAND, hit(crop));
		} finally {
			finish(server);
		}
		int wheat = 0;
		for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(8))) {
			wheat += item.getItem().is(Items.WHEAT) ? item.getItem().getCount() : 0;
			item.discard();
		}
		check(helper, wheat == 2, "doubled harvest " + wheat);
		helper.succeed();
	}

	@GameTest
	public void campSpawnIsBesideTheFire(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2.5);
		player.getAttribute(ModAttributes.CAMP_SPAWN).setBaseValue(1);
		BlockPos fire = helper.absolutePos(new BlockPos(3, 2, 5));
		for (BlockPos floor : BlockPos.betweenClosed(fire.offset(-1, -1, -1), fire.offset(1, -1, 1))) {
			helper.getLevel().setBlockAndUpdate(floor.immutable(), Blocks.STONE.defaultBlockState());
		}
		helper.getLevel().setBlockAndUpdate(fire, Blocks.CAMPFIRE.defaultBlockState());
		UseBlockCallback.EVENT.invoker().interact(player, helper.getLevel(), InteractionHand.MAIN_HAND, hit(fire));
		BlockPos spawn = player.getRespawnConfig().respawnData().pos();
		check(helper, spawn.getY() == fire.getY() && !spawn.equals(fire) && spawn.distManhattan(fire) <= 2, "beside the fire " + spawn);
		helper.succeed();
	}

	/** 사망 화면에 머무는 참가자는 자동으로 부활하고, 기록 없이 나가 있는 참가자는 시간이 지나면 탈락한다 */
	@GameTest
	public void absentPlayersDoNotBlockTheMatch(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer dead = player(helper, 2.5);
		ServerPlayer other = player(helper, 2.5);
		GameState state = begin(server, List.of(dead, other, player(helper, 2.5)));
		try {
			String gone = java.util.UUID.randomUUID().toString();
			state.setBattleRoyaleRun(state.battleRoyaleRun().withLives(gone, 2));
			dead.setHealth(0);
			long now = server.getTickCount();
			BattleRoyaleTestAccess.tickSecond(server, now);
			check(helper, server.getPlayerList().getPlayer(dead.getUUID()) == dead, "there is time to press the button");
			BattleRoyaleTestAccess.tickSecond(server, now + 300);
			ServerPlayer revived = server.getPlayerList().getPlayer(dead.getUUID());
			check(helper, revived != dead && revived.isAlive(), "respawned automatically");
			check(helper, state.battleRoyaleRun().livesOf(gone) == 2, "not eliminated yet");
			BattleRoyaleTestAccess.tickSecond(server, now + state.battleRoyaleSettings().options().disconnectSeconds() * 20L);
			check(helper, state.battleRoyaleRun().livesOf(gone) == 0, "eliminated after the disconnect time");
			check(helper, !state.battleRoyaleRun().forfeited().contains(gone), "unknown items are not cleared");
		} finally {
			finish(server);
		}
		helper.succeed();
	}

	/** 늦게 들어온 관전자도 대기실로 돌아오면 서바이벌, 스스로 관전하던 사람은 그대로 */
	@GameTest
	public void lateSpectatorsReturnToSurvival(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer late = player(helper, 2.5);
		ServerPlayer admin = player(helper, 2.5);
		admin.setGameMode(GameType.SPECTATOR);
		GameState state = begin(server, List.of(player(helper, 2.5), player(helper, 2.5)));
		BattleRoyaleTestAccess.connect(late);
		BattleRoyaleTestAccess.connect(admin);
		boolean spectating = late.gameMode.getGameModeForPlayer() == GameType.SPECTATOR;
		finish(server);
		check(helper, spectating, "late players spectate");
		check(helper, late.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "back to survival");
		check(helper, admin.gameMode.getGameModeForPlayer() == GameType.SPECTATOR, "a spectating admin stays");
		helper.succeed();
	}

	/** 배틀로얄에서 해골 기사는 적 플레이어를 노리고 주인은 노리지 않는다 */
	@GameTest
	public void summonsTargetRivals(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer owner = player(helper, 2.5);
		ServerPlayer enemy = player(helper, 5.5);
		Mob knight = Companions.summon(owner, Companions.Kind.SKELETON_KNIGHT);
		check(helper, !Companions.rival(knight, enemy), "not outside a battle royale");
		GameState state = begin(server, List.of(owner, enemy, player(helper, 2.5)));
		try {
			check(helper, !Companions.rival(knight, enemy), "not during peace time");
			state.setElapsedTicks(state.battleRoyaleSettings().peaceSeconds() * 20L);
			check(helper, Companions.rival(knight, owner) == false, "never the owner");
			check(helper, com.mayhem.combat.Targets.canHit(owner, enemy) == Companions.rival(knight, enemy), "same rule as skills");
		} finally {
			finish(server);
			knight.discard();
		}
		helper.succeed();
	}

	/** 활 쏘는 소환수의 화살에도 공격력 보너스가 붙는다 */
	@GameTest
	public void summonDamageAppliesToArrows(GameTestHelper helper) {
		ServerPlayer owner = player(helper, 2.5);
		owner.getAttribute(ModAttributes.SUMMON_DAMAGE).setBaseValue(0.25);
		Mob knight = Companions.summon(owner, Companions.Kind.SKELETON_KNIGHT);
		var arrow = EntityTypes.ARROW.create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
		float damage = com.mayhem.pet.TamerBonus.rangedBonus(knight.damageSources().arrow(arrow, knight), 4);
		float melee = com.mayhem.pet.TamerBonus.rangedBonus(knight.damageSources().mobAttack(knight), 4);
		knight.discard();
		check(helper, damage == 5 && melee == 4, "arrow " + damage + " melee " + melee);
		helper.succeed();
	}

	/** 10% 할인이 싼 품목에서도 쌓인다: 3조각 10번 = 27 */
	@GameTest
	public void smallDiscountsAddUp(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer player = player(helper, 2.5);
		begin(server, List.of(player, player(helper, 2.5), player(helper, 2.5)));
		int paid;
		try {
			player.getAttribute(com.mayhem.shop.ShopService.DISCOUNT).setBaseValue(0.1);
			AugmentService.addFragments(player, 100);
			int before = AugmentService.data(player).fragments();
			for (int i = 0; i < 10; i++) {
				check(helper, com.mayhem.shop.ShopService.buy(player, Mayhem.id("golden_apple")) == AugmentService.Result.OK, "buy " + i);
			}
			paid = before - AugmentService.data(player).fragments();
		} finally {
			finish(server);
		}
		check(helper, paid == 27, "10 apples cost " + paid);
		helper.succeed();
	}

	@GameTest
	public void superheroLandingBlocksActions(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2.5);
		check(helper, !com.mayhem.skill.DefenseSkills.locked(player), "free before");
		com.mayhem.skill.DefenseSkills.lock(player, 30);
		check(helper, com.mayhem.skill.DefenseSkills.locked(player), "locked");
		helper.succeed();
	}

	/** 사망 화면인 사람이 있을 때 게임을 시작해도 살아서 시작한다 */
	@GameTest
	public void deadPlayersAreRespawnedBeforeStart(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer dead = player(helper, 2.5);
		dead.setHealth(0);
		com.mayhem.game.PlayerReset.respawnIfDead(dead);
		ServerPlayer revived = server.getPlayerList().getPlayer(dead.getUUID());
		check(helper, revived != dead && revived.isAlive() && revived.connection.player == revived, "respawned");
		com.mayhem.game.PlayerReset.respawnIfDead(revived);
		check(helper, server.getPlayerList().getPlayer(dead.getUUID()) == revived, "the living are left alone");
		helper.succeed();
	}

	@GameTest
	public void hunterDoublesEliteFragments(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		state.reset();
		state.setBattleRoyale(false);
		state.start();
		int normal;
		int doubled;
		try {
			normal = eliteFragments(helper, 0);
			doubled = eliteFragments(helper, 1);
		} finally {
			state.reset();
		}
		check(helper, normal > 0 && doubled == normal * 2, normal + " -> " + doubled);
		helper.succeed();
	}

	private static int eliteFragments(GameTestHelper helper, double bonus) {
		ServerPlayer player = player(helper, 2.5);
		AugmentService.resetIfNewGame(player);
		player.getAttribute(ModAttributes.ELITE_FRAGMENT).setBaseValue(bonus);
		int before = AugmentService.data(player).fragments();
		Mob elite = com.mayhem.monster.Elites.spawn(helper.getLevel(), helper.absolutePos(new BlockPos(3, 2, 5)), Mayhem.id("undead"),
				EntityTypes.ZOMBIE);
		com.mayhem.monster.Elites.onDeath(elite, player.damageSources().playerAttack(player));
		elite.discard();
		return AugmentService.data(player).fragments() - before;
	}

	@GameTest
	public void lyreKeepsBiggerAbsorption(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2.5);
		player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_ABSORPTION).setBaseValue(20);
		ItemStack lyre = new ItemStack(com.mayhem.item.ModItems.BARD_LYRE);
		player.setAbsorptionAmount(16);
		lyre.getItem().onUseTick(helper.getLevel(), player, lyre, 72000 - 20);
		check(helper, player.getAbsorptionAmount() == 16, "kept " + player.getAbsorptionAmount());
		player.setAbsorptionAmount(2);
		lyre.getItem().onUseTick(helper.getLevel(), player, lyre, 72000 - 40);
		check(helper, player.getAbsorptionAmount() == 3, "raised " + player.getAbsorptionAmount());
		helper.succeed();
	}

	/** 석탄 1개(연료 칸이 바로 빔)로도 강철이 나온다 */
	@GameTest(maxTicks = 160)
	public void oneCoalSmeltsSteel(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2.5);
		player.getAttribute(com.mayhem.gear.Blacksmith.STEEL).setBaseValue(1);
		BlockPos pos = helper.absolutePos(new BlockPos(3, 2, 5));
		helper.getLevel().setBlockAndUpdate(pos, Blocks.BLAST_FURNACE.defaultBlockState());
		UseBlockCallback.EVENT.invoker().interact(player, helper.getLevel(), InteractionHand.MAIN_HAND, hit(pos));
		var furnace = (net.minecraft.world.Container) helper.getLevel().getBlockEntity(pos);
		furnace.setItem(0, new ItemStack(Items.IRON_INGOT));
		furnace.setItem(1, new ItemStack(Items.COAL));
		helper.runAfterDelay(130, () -> {
			check(helper, !furnace.getItem(2).isEmpty(), "steel " + furnace.getItem(0) + " " + furnace.getItem(1) + " " + furnace.getItem(2));
			furnace.clearContent();
			helper.succeed();
		});
	}

	/** 박제사: 위더의 네더의 별은 2개, 드래곤 경험치는 마지막으로 때린 사람이 박제사면 2배 */
	@GameTest
	public void taxidermistDoublesBossDrops(GameTestHelper helper) {
		ServerPlayer player = player(helper, 2.5);
		player.getAttribute(ModAttributes.TAXIDERMIST).setBaseValue(1);
		var wither = EntityTypes.WITHER.create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
		wither.snapTo(player.position());
		wither.setHealth(1);
		wither.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 50);
		int stars = 0;
		for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(6))) {
			stars += item.getItem().is(Items.NETHER_STAR) ? item.getItem().getCount() : 0;
			item.discard();
		}
		wither.discard();
		check(helper, stars == 2, "nether stars " + stars);

		var dragon = EntityTypes.ENDER_DRAGON.create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
		check(helper, com.mayhem.combat.Hunter.dragonExperience(dragon, 500) == 500, "nobody hit it");
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.invoker()
				.afterDamage(dragon, player.damageSources().playerAttack(player), 5, 5, false);
		check(helper, com.mayhem.combat.Hunter.dragonExperience(dragon, 500) == 1000, "double experience");
		helper.succeed();
	}

	/** 음악가 1단계: 음악가 증강을 하나라도 얻으면 귀속 붐박스를 게임마다 한 번 받는다 */
	@GameTest
	public void firstMusicianAugmentGivesBoombox(GameTestHelper helper) {
		GameState state = GameState.get(helper.getLevel().getServer());
		state.reset();
		state.setBattleRoyale(false);
		state.start();
		ServerPlayer player = player(helper, 2.5);
		try {
			AugmentService.resetIfNewGame(player);
			AugmentService.giveAugment(player, Mayhem.id("disco"), 1);
			AugmentService.giveAugment(player, Mayhem.id("lullaby"), 1);
		} finally {
			state.reset();
		}
		int count = 0;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(com.mayhem.item.ModItems.BOOMBOX) && stack.has(com.mayhem.item.ModItems.BOUND)) {
				count += stack.getCount();
			}
		}
		check(helper, count == 1, "boomboxes " + count);
		helper.succeed();
	}

	/** 불꽃 질주: 자기가 남긴 불길은 자신에게 붙지 않고 다른 사람에게는 붙는다 */
	@GameTest
	public void flameDashFireSparesTheCaster(GameTestHelper helper) {
		ServerPlayer caster = player(helper, 2.5);
		ServerPlayer other = player(helper, 5.5);
		BlockPos pos = caster.blockPosition();
		helper.getLevel().setBlockAndUpdate(pos.below(), Blocks.NETHERRACK.defaultBlockState());
		check(helper, Skills.get("flame_dash").run(new Skill.Context(caster, 1, null, 0)), "dashed");
		// 돌진이 끝나(10 tick) 불을 더 놓지 않을 때 확인한다
		helper.runAfterDelay(13, () -> {
			check(helper, helper.getLevel().getBlockState(pos).is(Blocks.FIRE), "fire left behind");
			check(helper, fireEffects(helper, pos, caster) == 0, "own fire does nothing to the caster");
			check(helper, fireEffects(helper, pos, other) > 0, "the fire still burns others");
			helper.getLevel().removeBlock(pos, false);
			helper.runAfterDelay(2, () -> {
				helper.getLevel().setBlockAndUpdate(pos, Blocks.FIRE.defaultBlockState());
				check(helper, fireEffects(helper, pos, caster) > 0, "a later fire on the same spot is an ordinary one");
				helper.getLevel().removeBlock(pos, false);
				helper.succeed();
			});
		});
	}

	private static int fireEffects(GameTestHelper helper, BlockPos pos, ServerPlayer player) {
		int[] count = {0};
		helper.getLevel().getBlockState(pos).entityInside(helper.getLevel(), pos, player, new InsideBlockEffectApplier() {
			@Override
			public void apply(InsideBlockEffectType type) {
				count[0]++;
			}

			@Override
			public void runBefore(InsideBlockEffectType type, Consumer<Entity> action) {
				count[0]++;
			}

			@Override
			public void runAfter(InsideBlockEffectType type, Consumer<Entity> action) {
				count[0]++;
			}
		}, true);
		return count[0];
	}

	static BlockHitResult hit(BlockPos pos) {
		return new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
	}

	static ServerPlayer player(GameTestHelper helper, double z) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.getAbilities().invulnerable = false;
		player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
		Vec3 at = helper.absoluteVec(new Vec3(3.5, 2, z));
		player.snapTo(at.x, at.y, at.z, 0, 0);
		player.setYHeadRot(0);
		return player;
	}

	static GameState begin(MinecraftServer server, List<ServerPlayer> players) {
		GameState state = GameState.get(server);
		state.reset();
		state.setBattleRoyale(true);
		state.setBattleRoyaleSettings(new BattleRoyaleSettings(2, 10_000, 9_000, 2, 600, 60, 0, 0.5F, 40, 10, 5, true));
		state.start();
		BattleRoyaleTestAccess.start(server, players);
		return state;
	}

	static void finish(MinecraftServer server) {
		GameState state = GameState.get(server);
		state.reset();
		BattleRoyale.onReset(server);
		state.setBattleRoyale(false);
		state.setBattleRoyaleSettings(BattleRoyaleSettings.DEFAULT);
	}

	static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}