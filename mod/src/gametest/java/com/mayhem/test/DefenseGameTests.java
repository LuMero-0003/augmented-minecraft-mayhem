package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentRegistry;
import com.mayhem.augment.AugmentService;
import com.mayhem.build.Builder;
import com.mayhem.combat.DamageHooks;
import com.mayhem.combat.Guards;
import com.mayhem.game.BattleRoyale;
import com.mayhem.game.BattleRoyaleSettings;
import com.mayhem.game.BattleRoyaleTestAccess;
import com.mayhem.game.BrOptions;
import com.mayhem.game.GameState;
import com.mayhem.skill.DefenseSkills;
import com.mayhem.skill.SkillService;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** 배틀로얄 전용 방어 증강(2026-12-16). mock 플레이어는 무적 능력을 꺼서 실제 피해 계산을 태운다. */
public class DefenseGameTests {
	private static final String[] ACTIVES = {"emergency_barrier", "iron_will", "blade_ward", "portable_cover", "decoy", "bramble_wall",
			"ice_shell", "phase_shift", "guardian_dome", "karma"};

	@GameTest
	public void finalDamageGuards(GameTestHelper helper) {
		ServerPlayer player = player(helper, "burst_guard");
		Zombie zombie = zombie(helper, 5);
		DamageSource melee = helper.getLevel().damageSources().mobAttack(zombie);
		near(helper, Guards.finalDamage(player, melee, 20), 14, "burst: 8 + 12 / 2");
		near(helper, Guards.finalDamage(player, melee, 8), 8, "burst: 8 is untouched");
		player = player(helper, "aegis");
		near(helper, Guards.finalDamage(player, melee, 100), 8, "aegis: at most 40% of 20");
		player = player(helper, "adaptive_armor");
		for (float expected : new float[] {10, 9.5F, 9, 8.5F, 8, 7.5F, 7.5F}) {
			near(helper, Guards.finalDamage(player, melee, 10), expected, "adaptive stacks");
		}
		near(helper, Guards.finalDamage(player, helper.getLevel().damageSources().explosion(null, zombie), 10), 10, "another kind resets");
		helper.succeed();
	}

	@GameTest
	public void damageTakenScales(GameTestHelper helper) {
		Zombie zombie = zombie(helper, 5);
		DamageSource melee = helper.getLevel().damageSources().mobAttack(zombie);
		ServerPlayer hide = player(helper, "thick_hide");
		near(helper, DamageHooks.modify(hide, melee, 10), 9.2F, "thick hide: melee -8%");
		near(helper, DamageHooks.modify(hide, hide.damageSources().fall(), 10), 10, "thick hide: not falls");
		ServerPlayer wounded = player(helper, "tourniquet");
		near(helper, DamageHooks.modify(wounded, wounded.damageSources().onFire(), 10), 6, "tourniquet: fire -40%");
		near(helper, DamageHooks.modify(wounded, wounded.damageSources().wither(), 10), 6, "tourniquet: wither -40%");
		near(helper, DamageHooks.modify(wounded, melee, 10), 10, "tourniquet: not melee");
		ServerPlayer eyes = player(helper, "eyes_behind");
		eyes.setYRot(180);
		eyes.setYHeadRot(180);
		near(helper, DamageHooks.modify(eyes, melee, 10), 7.5F, "eyes behind: -25% from behind");
		eyes.setYRot(0);
		eyes.setYHeadRot(0);
		near(helper, DamageHooks.modify(eyes, melee, 10), 10, "eyes behind: not from the front");
		near(helper, (float) Guards.outnumbered(1), 0, "outnumbered: one enemy");
		near(helper, (float) Guards.outnumbered(3), 0.15F, "outnumbered: three enemies");
		near(helper, (float) Guards.outnumbered(9), 0.2F, "outnumbered: capped");
		helper.succeed();
	}

	@GameTest(maxTicks = 300)
	public void platesAndOrbsRefill(GameTestHelper helper) {
		ServerPlayer player = player(helper, "armor_plates");
		AugmentService.giveAugment(player, Mayhem.id("guardian_orbs"), 1);
		Zombie zombie = zombie(helper, 5);
		DamageSource melee = helper.getLevel().damageSources().mobAttack(zombie);
		helper.runAfterDelay(3, () -> {
			near(helper, Guards.finalDamage(player, melee, 3), 3, "small hits keep the plates");
			for (int i = 0; i < 3; i++) {
				near(helper, Guards.finalDamage(player, melee, 8), 4, "plate " + i);
			}
			near(helper, Guards.finalDamage(player, melee, 8), 8, "no plates left");
			check(helper, !DamageHooks.immune(player, arrowHit(helper, zombie)), "no orb yet");
		});
		helper.runAfterDelay(260, () -> {
			near(helper, Guards.finalDamage(player, melee, 8), 4, "a plate came back");
			check(helper, DamageHooks.immune(player, arrowHit(helper, zombie)), "an orb blocks a projectile");
			check(helper, !DamageHooks.immune(player, arrowHit(helper, zombie)), "only once");
			check(helper, !DamageHooks.immune(player, melee), "orbs ignore melee");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 200)
	public void painSplitSpreadsDamage(GameTestHelper helper) {
		ServerPlayer player = player(helper, "pain_split");
		check(helper, player.hurtServer(helper.getLevel(), player.damageSources().generic(), 10), "hurt");
		near(helper, player.getHealth(), 13, "70% at once");
		helper.runAfterDelay(100, () -> {
			near(helper, player.getHealth(), 10, "the rest over 4 seconds");
			player.setHealth(2);
			ready(player);
			player.hurtServer(helper.getLevel(), player.damageSources().generic(), 1);
			check(helper, player.isAlive(), "survives the first part");
			helper.succeed();
		});
	}

	@GameTest
	public void parryAndPerfectGuard(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerPlayer plain = player(helper, "padded_armor");
		Zombie zombie = zombie(helper, 5);
		raise(plain);
		check(helper, plain.getItemBlockingWith() == null, "vanilla shields need 5 ticks");

		ServerPlayer parry = player(helper, "shield_parry");
		raise(parry);
		float health = parry.getHealth();
		parry.hurtServer(level, level.damageSources().mobAttack(zombie), 6);
		near(helper, parry.getHealth(), health, "parry blocks at once");
		check(helper, zombie.hasEffect(MobEffects.SLOWNESS) && zombie.hasEffect(MobEffects.WEAKNESS), "parry weakens the attacker");
		ready(parry);
		parry.hurtServer(level, level.damageSources().mobAttack(zombie), 6);
		check(helper, parry.getHealth() < health, "parry is on cooldown");

		ServerPlayer guard = player(helper, "perfect_guard");
		AugmentService.giveAugment(guard, Mayhem.id("shield_training"), 1);
		guard.setYRot(180);
		guard.setYHeadRot(180);
		raise(guard);
		float before = zombie.getHealth();
		health = guard.getHealth();
		guard.hurtServer(level, level.damageSources().mobAttack(zombie), 10);
		near(helper, guard.getHealth(), health, "blocks from behind");
		check(helper, zombie.getHealth() < before, "reflects 30%");
		check(helper, !guard.getMainHandItem().isDamaged(), "shield keeps its durability");
		helper.succeed();
	}

	@GameTest
	public void pocketTotemWorksFromInventory(GameTestHelper helper) {
		ServerPlayer player = player(helper, "padded_armor");
		player.getInventory().setItem(20, new ItemStack(Items.TOTEM_OF_UNDYING));
		AugmentService.giveAugment(player, Mayhem.id("small_totem"), 1);
		player.getInventory().clearContent();
		player.getInventory().setItem(20, new ItemStack(Items.TOTEM_OF_UNDYING));
		player.hurtServer(helper.getLevel(), player.damageSources().generic(), 1000);
		check(helper, player.isAlive() && player.getHealth() >= 1, "survived");
		check(helper, player.getInventory().getItem(20).isEmpty(), "totem used");
		helper.succeed();
	}

	@GameTest
	public void sansDodgesAlmostEverything(GameTestHelper helper) {
		ServerPlayer player = player(helper, "sans");
		AugmentService.giveAugment(player, Mayhem.id("juggernaut"), 1);
		near(helper, player.getMaxHealth(), 1, "max health stays 1");
		int hurt = 0;
		int affected = 0;
		for (int i = 0; i < 3000; i++) {
			hurt += DamageHooks.immune(player, player.damageSources().generic()) ? 0 : 1;
			affected += Guards.allowEffect(player, new MobEffectInstance(MobEffects.SPEED, 20)) ? 1 : 0;
		}
		check(helper, hurt > 5 && hurt < 70, "1% of 3000 hits land: " + hurt);
		check(helper, affected > 5 && affected < 70, "1% of 3000 effects land: " + affected);
		check(helper, !DamageHooks.immune(player, player.damageSources().genericKill()), "/kill still works");
		helper.succeed();
	}

	@GameTest
	public void overhealBecomesAbsorption(GameTestHelper helper) {
		ServerPlayer player = player(helper, "overheal_barrier");
		player.setHealth(18);
		player.heal(6);
		near(helper, player.getHealth(), 20, "healed");
		near(helper, player.getAbsorptionAmount(), 2, "half of the 4 extra");
		player.heal(100);
		near(helper, player.getAbsorptionAmount(), 6, "capped at 6");
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void everyDefenseActiveRuns(GameTestHelper helper) {
		// 아래에서 여는 수호 결계가 피해를 줄이므로 먼저 확인한다
		ServerPlayer rewind = player(helper, "wound_rewind");
		rewind.hurtServer(helper.getLevel(), rewind.damageSources().generic(), 10);
		check(helper, SkillService.useActive(rewind, 0) == SkillService.Result.OK, "wound rewind");
		near(helper, rewind.getHealth(), 16, "60% of 10 came back");
		for (String id : ACTIVES) {
			ServerPlayer player = player(helper, id);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			SkillService.Result result = SkillService.useActive(player, 0);
			check(helper, result == SkillService.Result.OK, id + " " + result);
		}
		helper.runAfterDelay(135, () -> {
			BlockPos.betweenClosed(helper.absolutePos(new BlockPos(0, 1, 0)), helper.absolutePos(new BlockPos(7, 6, 7)))
					.forEach(pos -> check(helper, !helper.getLevel().getBlockState(pos).is(Builder.COVER), "cover is gone"));
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 150)
	public void karmaReturnsPreventedDamage(GameTestHelper helper) {
		ServerPlayer player = player(helper, "karma");
		Zombie zombie = zombie(helper, 5);
		SkillService.useActive(player, 0);
		near(helper, Guards.finalDamage(player, helper.getLevel().damageSources().generic(), 10), 6, "karma: -40%");
		helper.runAfterDelay(90, () -> {
			near(helper, zombie.getHealth(), zombie.getMaxHealth() - 8, "twice the 4 prevented");
			near(helper, Guards.finalDamage(player, helper.getLevel().damageSources().generic(), 10), 10, "karma is over");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void iceShellAndPhaseShiftProtect(GameTestHelper helper) {
		ServerPlayer phased = player(helper, "phase_shift");
		check(helper, SkillService.useActive(phased, 0) == SkillService.Result.OK, "phase shift");
		check(helper, DefenseSkills.locked(phased), "cannot act while phased");
		check(helper, !phased.hurtServer(helper.getLevel(), phased.damageSources().generic(), 10), "no damage while phased");
		ServerPlayer player = player(helper, "ice_shell");
		// 언데드는 바닐라에서 빙결 면역
		var pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(3, 2, 5));
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.OK, "ice shell");
		check(helper, DefenseSkills.locked(player), "cannot act inside the ice");
		check(helper, !player.hurtServer(helper.getLevel(), player.damageSources().generic(), 10), "no damage inside the ice");
		near(helper, (float) player.getAttributeValue(Attributes.MOVEMENT_SPEED), 0, "cannot move");
		helper.runAfterDelay(55, () -> {
			check(helper, !DefenseSkills.locked(player), "ice is broken");
			check(helper, player.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0, "can move again");
			check(helper, com.mayhem.combat.Frost.frozen(pig), "enemies are frozen");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 200)
	public void decoyRunsAndVanishes(GameTestHelper helper) {
		ServerPlayer player = player(helper, "decoy");
		Vec3 start = player.position();
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.OK, "decoy");
		check(helper, player.hasEffect(MobEffects.INVISIBILITY), "owner is hidden");
		List<Mannequin> bodies = helper.getLevel().getEntitiesOfClass(Mannequin.class, player.getBoundingBox().inflate(1),
				m -> m.entityTags().contains("mayhem_decoy"));
		check(helper, bodies.size() == 1, "one decoy " + bodies.size());
		Mannequin body = bodies.getFirst();
		near(helper, body.getMaxHealth(), 10, "10 health");
		helper.runAfterDelay(10, () -> check(helper, body.position().distanceTo(start) > 1, "it runs forward"));
		helper.runAfterDelay(130, () -> {
			check(helper, body.isRemoved(), "gone after 6 seconds");
			helper.succeed();
		});
	}

	@GameTest
	public void bladeWardTurnsProjectiles(GameTestHelper helper) {
		ServerPlayer player = player(helper, "blade_ward");
		Zombie zombie = zombie(helper, 6);
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.NO_EFFECT, "needs a blade");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.OK, "blade ward");
		Arrow front = arrow(helper, zombie, player.getEyePosition().add(0, 0, 2), new Vec3(0, 0, -1));
		Arrow behind = arrow(helper, zombie, player.getEyePosition().add(0, 0, -2), new Vec3(0, 0, 1));
		check(helper, DefenseSkills.wards(player, front), "front is covered");
		check(helper, !DefenseSkills.wards(player, behind), "back is open");
		player.deflection(front).deflect(front, player, player.getRandom(), Vec3.ZERO);
		check(helper, front.getDeltaMovement().z > 0, "sent back");
		helper.runAfterDelay(2, () -> {
			check(helper, front.getOwner() == player, "now belongs to the defender");
			helper.succeed();
		});
	}

	@GameTest
	public void coverLetsOwnArrowsThrough(GameTestHelper helper) {
		ServerPlayer player = player(helper, "portable_cover");
		Zombie zombie = zombie(helper, 6);
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.OK, "cover");
		BlockPos wall = player.blockPosition().relative(player.getDirection(), 2);
		BlockState state = helper.getLevel().getBlockState(wall);
		check(helper, state.is(Builder.COVER) && helper.getLevel().getBlockState(wall.above()).is(Builder.COVER), "wall is up " + state);
		Arrow mine = arrow(helper, player, player.getEyePosition(), new Vec3(0, 0, 1));
		Arrow theirs = arrow(helper, zombie, player.getEyePosition(), new Vec3(0, 0, 1));
		check(helper, state.getCollisionShape(helper.getLevel(), wall, CollisionContext.of(mine)).isEmpty(), "own arrows pass");
		check(helper, !state.getCollisionShape(helper.getLevel(), wall, CollisionContext.of(theirs)).isEmpty(), "enemy arrows stop");
		check(helper, !state.getCollisionShape(helper.getLevel(), wall, CollisionContext.of(player)).isEmpty(), "players are blocked");
		helper.succeed();
	}

	@GameTest
	public void guardianChainSharesTeamDamage(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		List<ServerPlayer> players = List.of(player(helper, "guardian_chain"), player(helper, "guardian_chain"),
				player(helper, "guardian_chain"), player(helper, "guardian_chain"));
		GameState state = GameState.get(server);
		state.reset();
		state.setBattleRoyale(true);
		state.setBattleRoyaleSettings(new BattleRoyaleSettings(2, 10_000, 9_000, 2, 600, 60, 0, 0.5F, 40, 10, 5, true)
				.withOptions(new BrOptions(10, false, false, false, 0, 0, 2, 60, true)));
		state.start();
		BattleRoyaleTestAccess.start(server, players);
		try {
			check(helper, !Guards.bastion(state.battleRoyaleRun()), "last bastion: all teams are alive");
			ServerPlayer victim = players.getFirst();
			ServerPlayer mate = players.stream().skip(1)
					.filter(p -> state.battleRoyaleRun().sameTeam(victim.getStringUUID(), p.getStringUUID())).findFirst().orElseThrow();
			for (ServerPlayer p : players) {
				AugmentService.giveAugment(p, Mayhem.id("guardian_chain"), 1);
				place(helper, p);
				p.setHealth(p.getMaxHealth());
			}
			float health = mate.getHealth();
			near(helper, Guards.finalDamage(victim, victim.damageSources().generic(), 10), 8, "20% is taken over");
			near(helper, mate.getHealth(), health - 1, "halved for the teammate");
			mate.setHealth(5);
			near(helper, Guards.finalDamage(victim, victim.damageSources().generic(), 10), 10, "stops at low health");
		} finally {
			state.reset();
			BattleRoyale.onReset(server);
			state.setBattleRoyale(false);
			state.setBattleRoyaleSettings(BattleRoyaleSettings.DEFAULT);
		}
		helper.succeed();
	}

	/** 최후의 보루는 팀전 전용, 수호자 시너지는 2/4/6/8/10단계(모든 모드) */
	@GameTest
	public void dataFlags(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		var teamOnly = AugmentRegistry.lookup(server).listElements().filter(h -> h.value().teamOnly())
				.map(h -> h.key().identifier().getPath()).toList();
		check(helper, teamOnly.equals(List.of("last_bastion")), "team only: " + teamOnly);
		ServerPlayer player = player(helper, "padded_armor");
		AugmentRegistry.lookup(server).listElements().filter(h -> h.value().tags().contains("guardian"))
				.filter(h -> !h.key().identifier().getPath().equals("padded_armor")).limit(9)
				.forEach(h -> AugmentService.giveAugment(player, h.key().identifier(), 1));
		check(helper, AugmentService.tagCounts(server, AugmentService.data(player)).getOrDefault("guardian", 0) >= 10, "10 guardians");
		helper.succeed();
	}

	private static ServerPlayer player(GameTestHelper helper, String augment) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.getAbilities().invulnerable = false;
		// 클라이언트 로딩이 끝나기 전에는 바닐라가 모든 피해를 막는다
		player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
		place(helper, player);
		AugmentService.giveAugment(player, Mayhem.id(augment), 1);
		check(helper, AugmentService.data(player).owned().containsKey(Mayhem.id(augment)), "has " + augment);
		player.setHealth(player.getMaxHealth());
		return player;
	}

	/** (3, 2, 2)에서 +z를 보게 세운다 */
	private static void place(GameTestHelper helper, ServerPlayer player) {
		Vec3 at = helper.absoluteVec(new Vec3(3.5, 2, 2.5));
		player.snapTo(at.x, at.y, at.z, 0, 0);
		player.setYHeadRot(0);
	}

	/** 햇빛에 타지 않는 허스크 */
	private static Zombie zombie(GameTestHelper helper, int z) {
		return helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 2, z));
	}

	private static void raise(ServerPlayer player) {
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
		player.startUsingItem(InteractionHand.MAIN_HAND);
	}

	/** 피격 무적 시간을 없앤다 */
	private static void ready(ServerPlayer player) {
		player.damageCooldownTime = 0;
	}

	private static Arrow arrow(GameTestHelper helper, net.minecraft.world.entity.LivingEntity owner, Vec3 at, Vec3 motion) {
		Arrow arrow = new Arrow(EntityTypes.ARROW, helper.getLevel());
		arrow.setPos(at);
		arrow.setDeltaMovement(motion);
		arrow.setOwner(owner);
		return arrow;
	}

	private static DamageSource arrowHit(GameTestHelper helper, Zombie owner) {
		return helper.getLevel().damageSources().arrow(arrow(helper, owner, owner.position(), Vec3.ZERO), owner);
	}

	private static void near(GameTestHelper helper, float actual, float expected, String message) {
		check(helper, Math.abs(actual - expected) < 0.02, message + ": " + actual + " != " + expected);
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
