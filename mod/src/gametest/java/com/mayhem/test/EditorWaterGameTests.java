package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.ModAttributes;
import com.mayhem.combat.Archery;
import com.mayhem.combat.WaterPrison;
import com.mayhem.fx.SkillFx;
import com.mayhem.game.GameState;
import com.mayhem.pet.Companions;
import com.mayhem.pet.PetCombat;
import com.mayhem.wild.Sailor;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** 2026-12-17 편집기 메모 반영: 소환수 공격, 유도 제한, 박쥐 정찰대, 포세이돈·물 감옥. */
public class EditorWaterGameTests {
	@GameTest(maxTicks = 200)
	public void vexAttacksEnemies(GameTestHelper helper) {
		attacksZombie(helper, Companions.Kind.VEX);
	}

	@GameTest(maxTicks = 200)
	public void bearAttacksEnemies(GameTestHelper helper) {
		attacksZombie(helper, Companions.Kind.POLAR_BEAR);
	}

	private static void attacksZombie(GameTestHelper helper, Companions.Kind kind) {
		ServerPlayer owner = start(helper);
		Mob pet = summon(helper, owner, kind);
		Zombie zombie = dummy(helper);
		int[] hits = new int[1];
		float[] last = {zombie.getHealth()};
		for (int t = 1; t < 170; t++) {
			helper.runAfterDelay(t, () -> {
				if (zombie.getHealth() < last[0]) {
					hits[0]++;
				}
				last[0] = zombie.getHealth();
			});
		}
		helper.runAfterDelay(170, () -> {
			float lost = 200 - zombie.getHealth();
			String target = String.valueOf(pet.getTarget());
			dismiss(owner, kind);
			zombie.discard();
			// 북극곰은 걸어가는 시간이 있고, 벡스는 바로 여러 번 때린다
			check(helper, lost > 0 && (kind != Companions.Kind.VEX || hits[0] >= 3), kind + " hit " + hits[0] + " times, target " + target);
			helper.succeed();
		});
	}

	/** 벡스는 벽 너머의 적도 노린다(벽을 지나다니므로). 북극곰은 보이는 적만. */
	@GameTest
	public void vexTargetsThroughWalls(GameTestHelper helper) {
		ServerPlayer owner = start(helper);
		Mob vex = summon(helper, owner, Companions.Kind.VEX);
		Zombie zombie = dummy(helper);
		for (int x = 0; x < 8; x++) {
			for (int y = 2; y < 6; y++) {
				helper.setBlock(new BlockPos(x, y, 3), Blocks.STONE);
			}
		}
		check(helper, !vex.hasLineOfSight(zombie), "wall blocks the view");
		PetCombat.update(owner);
		check(helper, vex.getTarget() != null, "vex targets an enemy behind a wall");
		dismiss(owner, Companions.Kind.VEX);
		zombie.discard();
		helper.succeed();
	}

	/** 플레이어를 몹보다 먼저 노린다. 주인과 싸운 플레이어는 게임 중이 아니어도 노리고, 그 밖에는 PVP가 켜진 게임에서만. */
	@GameTest
	public void petsPreferPlayers(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer owner = EffectFixGameTests.player(helper, 1.5);
		ServerPlayer enemy = survivalPlayer(helper, 5.5);
		GameState state = GameState.get(server);
		state.reset();
		state.setBattleRoyale(false);
		Zombie zombie = dummy(helper);
		Mob bear = summon(helper, owner, Companions.Kind.POLAR_BEAR);
		Wolf wolf = helper.spawn(EntityTypes.WOLF, new BlockPos(2, 2, 2), EntitySpawnReason.COMMAND);
		wolf.tame(owner);
		wolf.setOrderedToSit(false);
		PetCombat.update(owner);
		check(helper, bear.getTarget() instanceof Mob, "lobby: attacks the zombie, not a bystander: " + bear.getTarget());
		check(helper, wolf.getTarget() instanceof Mob, "tamed wolf attacks the zombie: " + wolf.getTarget());

		enemy.hurtServer(helper.getLevel(), owner.damageSources().playerAttack(owner), 1F);
		PetCombat.update(owner);
		check(helper, bear.getTarget() == enemy, "attacks the player its owner fights: " + bear.getTarget());
		check(helper, wolf.getTarget() == enemy, "tamed wolf too: " + wolf.getTarget());

		wolf.setOrderedToSit(true);
		wolf.setTarget(null);
		PetCombat.update(owner);
		check(helper, wolf.getTarget() == null, "a sitting wolf stays");
		dismiss(owner, Companions.Kind.POLAR_BEAR);

		EffectFixGameTests.begin(server, List.of(owner, enemy, EffectFixGameTests.player(helper, 1.5)));
		try {
			owner.snapTo(helper.absoluteVec(new Vec3(3.5, 2, 1.5)));
			enemy.snapTo(helper.absoluteVec(new Vec3(3.5, 2, 5.5)));
			Mob hunter = summon(helper, owner, Companions.Kind.POLAR_BEAR);
			PetCombat.update(owner);
			check(helper, hunter.getTarget() == enemy, "battle royale: hunts players: " + hunter.getTarget());
		} finally {
			dismiss(owner, Companions.Kind.POLAR_BEAR);
			EffectFixGameTests.finish(server);
			server.getPlayerList().remove(enemy);
			zombie.discard();
			wolf.discard();
		}
		helper.succeed();
	}

	@GameTest
	public void batScoutIgnoresSuffocation(GameTestHelper helper) {
		ServerPlayer owner = start(helper);
		Mob bat = summon(helper, owner, Companions.Kind.BAT);
		check(helper, !bat.hurtServer(helper.getLevel(), bat.damageSources().inWall(), 1F), "no suffocation damage");
		check(helper, bat.hurtServer(helper.getLevel(), bat.damageSources().generic(), 1F), "other damage still works");
		dismiss(owner, Companions.Kind.BAT);
		helper.succeed();
	}

	/** 박쥐가 예전 한계(5칸)보다 멀리 나가고, 정찰 범위 안에 머문다. */
	@GameTest(maxTicks = 320)
	public void batScoutRoams(GameTestHelper helper) {
		ServerPlayer owner = start(helper);
		// 시험 구역은 배리어로 막혀 있으므로 그 위 하늘에서 본다
		owner.snapTo(helper.absoluteVec(new Vec3(1.5, 40, 1.5)));
		Mob bat = summon(helper, owner, Companions.Kind.BAT);
		double[] far = new double[1];
		for (int t = 5; t <= 300; t += 5) {
			helper.runAfterDelay(t, () -> far[0] = Math.max(far[0], bat.distanceTo(owner)));
		}
		helper.runAfterDelay(301, () -> {
			dismiss(owner, Companions.Kind.BAT);
			check(helper, far[0] > 10 && far[0] < Companions.LEASH + 4, "farthest " + far[0]);
			helper.succeed();
		});
	}

	/** 3초 안에 맞지 않은 유도 화살은 더 꺾이지 않는다. */
	@GameTest(maxTicks = 120)
	public void homingEndsAfterThreeSeconds(GameTestHelper helper) {
		ServerPlayer owner = start(helper);
		owner.getAttribute(Archery.HOMING).setBaseValue(1);
		Zombie zombie = dummy(helper);
		owner.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, zombie.getBoundingBox().getCenter());
		Arrow arrow = new Arrow(helper.getLevel(), owner, new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
		arrow.setNoGravity(true);
		Vec3 high = helper.absoluteVec(new Vec3(4.5, 7, 1.5));
		arrow.setPos(high);
		arrow.setDeltaMovement(0, 0.02, 0.12);
		helper.getLevel().addFreshEntity(arrow);
		Archery.onShot(owner, arrow);
		// 대상에 닿지 않게 매 tick 되돌려 놓고 방향만 본다
		Vec3 away = new Vec3(0, 0.12, 0);
		for (int t = 1; t <= 80; t++) {
			int tick = t;
			helper.runAfterDelay(t, () -> {
				boolean steered = arrow.getDeltaMovement().normalize().dot(away.normalize()) < 0.97;
				if (tick == 30) {
					check(helper, steered, "homing while fresh");
				} else if (tick == 70) {
					check(helper, !steered, "released after 3 seconds: " + arrow.getDeltaMovement());
					arrow.discard();
					zombie.discard();
					helper.succeed();
				}
				arrow.setPos(high);
				arrow.setDeltaMovement(away);
			});
		}
	}

	/** 화살 효과와 물 감옥은 포세이돈이 있을 때 던진 삼지창에만. */
	@GameTest
	public void poseidonGatesArrowEffects(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		player.getAttribute(Archery.DAMAGE).setBaseValue(0.5);
		player.getAttribute(Archery.BOUNCE).setBaseValue(2);
		player.getAttribute(Archery.FREEZE).setBaseValue(3);
		player.getAttribute(ModAttributes.CRIT_CHANCE).setBaseValue(0);
		Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(4, 2, 5), EntitySpawnReason.COMMAND);
		cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
		cow.setHealth(200);

		ThrownTrident plain = trident(helper, player);
		Sailor.onThrown(player, plain);
		check(helper, !Archery.arrowEffects(plain) && plain.getAttached(Archery.BOUNCES) == null, "no arrow effects without Poseidon");
		check(helper, Math.abs(Sailor.throwDamage(plain, 8F) - 8F) < 0.01F, "plain damage " + Sailor.throwDamage(plain, 8F));
		cow.hurtServer(helper.getLevel(), plain.damageSources().trident(plain, player), 8F);
		check(helper, !cow.hasEffect(MobEffects.FREEZING) && !WaterPrison.active(cow), "plain hit has no extra effect");
		plain.discard();

		AugmentService.giveAugment(player, Mayhem.id("poseidon"), 1);
		ThrownTrident blessed = trident(helper, player);
		Sailor.onThrown(player, blessed);
		check(helper, Archery.arrowEffects(blessed) && blessed.getAttached(Archery.BOUNCES) == 2, "arrow effects with Poseidon");
		check(helper, Math.abs(Sailor.throwDamage(blessed, 8F) - 12F) < 0.01F, "8 x 1.5, got " + Sailor.throwDamage(blessed, 8F));
		cow.damageCooldownTime = 0;
		cow.hurtServer(helper.getLevel(), blessed.damageSources().trident(blessed, player), 8F);
		MobEffectInstance prison = cow.getEffect(WaterPrison.EFFECT);
		check(helper, cow.hasEffect(MobEffects.FREEZING), "freezing arrows apply");
		check(helper, prison != null && prison.getAmplifier() == 1 && prison.getDuration() == 60, "Water Prison II for 3 s: " + prison);
		check(helper, WaterPrison.owner(cow) == player, "remembers who trapped it");
		blessed.discard();
		cow.discard();
		helper.succeed();
	}

	/** 물 밖에서 I = 물속 속도, II = 1.5배, III = 2배로 산소가 준다. 수중 호흡이 있으면 줄지 않는다. */
	@GameTest(maxTicks = 80)
	public void waterPrisonDrainsAir(GameTestHelper helper) {
		Cow[] cows = new Cow[4];
		int[] air = new int[4];
		for (int i = 0; i < 4; i++) {
			cows[i] = helper.spawn(EntityTypes.COW, new BlockPos(1 + 2 * (i % 2), 2, 1 + 3 * (i / 2)), EntitySpawnReason.COMMAND);
			cows[i].setNoAi(true);
			cows[i].addEffect(new MobEffectInstance(WaterPrison.EFFECT, 200, Math.min(i, 2)));
		}
		cows[3].addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 200));
		helper.runAfterDelay(5, () -> {
			for (int i = 0; i < 4; i++) {
				air[i] = cows[i].getAirSupply();
			}
		});
		helper.runAfterDelay(45, () -> {
			int[] lost = new int[4];
			for (int i = 0; i < 4; i++) {
				lost[i] = air[i] - cows[i].getAirSupply();
			}
			check(helper, lost[0] == 40 && lost[1] == 60 && lost[2] == 80 && lost[3] == 0, "air lost " + java.util.Arrays.toString(lost));
			check(helper, bubbles(helper, cows[0]) == 1, "one bubble on the head: " + bubbles(helper, cows[0]));
			cows[0].removeEffect(WaterPrison.EFFECT);
		});
		helper.runAfterDelay(50, () -> {
			check(helper, bubbles(helper, cows[0]) == 0, "bubble ends with the effect");
			for (Cow cow : cows) {
				cow.discard();
			}
			helper.succeed();
		});
	}

	/** 산소가 0이 되면 물 밖에서도 익사한다. */
	@GameTest(maxTicks = 120)
	public void waterPrisonDrowns(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(4, 2, 4), EntitySpawnReason.COMMAND);
		cow.setNoAi(true);
		cow.setHealth(2);
		cow.setAirSupply(5);
		check(helper, WaterPrison.apply(cow, 100, 2, player), "trapped");
		helper.runAfterDelay(40, () -> {
			check(helper, !cow.isAlive(), "drowned on land, air " + cow.getAirSupply() + ", health " + cow.getHealth());
			check(helper, cow.getKillCredit() == player, "credited to the thrower");
			helper.succeed();
		});
	}

	/** mock 플레이어는 항상 크리에이티브로 판정되어 공격 대상이 되지 않으므로 진짜 서바이벌 플레이어를 접속시킨다. */
	private static ServerPlayer survivalPlayer(GameTestHelper helper, double z) {
		MinecraftServer server = helper.getLevel().getServer();
		var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(
				new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "survival-test"), false);
		ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
		var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
		new io.netty.channel.embedded.EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, cookie);
		player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
		Vec3 at = helper.absoluteVec(new Vec3(3.5, 2, z));
		player.snapTo(at.x, at.y, at.z, 0, 0);
		return player;
	}

	private static long bubbles(GameTestHelper helper, Entity target) {
		return helper.getLevel().getEntitiesOfClass(SkillFx.class, target.getBoundingBox().inflate(1),
				fx -> fx.kind().equals(WaterPrison.FX) && fx.followed() == target && !fx.isRemoved()).size();
	}

	private static ThrownTrident trident(GameTestHelper helper, ServerPlayer player) {
		ThrownTrident trident = new ThrownTrident(helper.getLevel(), player, new ItemStack(Items.TRIDENT));
		trident.setDeltaMovement(0, 0, 1);
		return trident;
	}

	private static Mob summon(GameTestHelper helper, ServerPlayer owner, Companions.Kind kind) {
		owner.getAttribute(kind.attribute).setBaseValue(1);
		Companions.tick(owner);
		check(helper, Companions.companion(owner, kind) instanceof Mob, "summoned " + kind);
		return (Mob) Companions.companion(owner, kind);
	}

	private static void dismiss(ServerPlayer owner, Companions.Kind kind) {
		owner.getAttribute(kind.attribute).setBaseValue(0);
		Companions.tick(owner);
	}

	private static Zombie dummy(GameTestHelper helper) {
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(4, 2, 5), EntitySpawnReason.COMMAND);
		zombie.setBaby(false);
		zombie.setNoAi(true);
		zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
		zombie.setHealth(200);
		zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.STONE_BUTTON));
		return zombie;
	}

	private static ServerPlayer start(GameTestHelper helper) {
		GameState state = GameState.get(helper.getLevel().getServer());
		state.reset();
		if (state.battleRoyale()) {
			state.setBattleRoyale(false);
		}
		state.start();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
		AugmentService.resetIfNewGame(player);
		return player;
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
