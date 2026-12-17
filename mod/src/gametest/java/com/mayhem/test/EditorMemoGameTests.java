package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.ModAttributes;
import com.mayhem.gear.BattleForging;
import com.mayhem.game.GameState;
import com.mayhem.item.ModItems;
import com.mayhem.pet.Companions;
import com.mayhem.skill.SkillService;
import com.mayhem.wild.Sailor;
import com.mayhem.wild.Vagabond;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 2026-12-16 편집기 메모 반영: 소환수·노숙·공허 걸음 버그, 대기실 스킬, 삼지창, 단검, 실전 단조. */
public class EditorMemoGameTests {
	/** 종류마다 속성이 플레이어에게 붙어 있어야 소환된다(박쥐·벡스가 빠져 있던 버그). */
	@GameTest
	public void everyCompanionKindIsSummoned(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		for (Companions.Kind kind : Companions.Kind.values()) {
			check(helper, player.getAttribute(kind.attribute) != null, "player has no attribute for " + kind);
		}
		for (String augment : new String[] {"bat_scouts", "vex_pact"}) {
			AugmentService.giveAugment(player, Mayhem.id(augment), 1);
		}
		Companions.tick(player);
		for (Companions.Kind kind : new Companions.Kind[] {Companions.Kind.BAT, Companions.Kind.BAT_2, Companions.Kind.VEX,
				Companions.Kind.VEX_2}) {
			check(helper, Companions.companion(player, kind) != null, "not summoned: " + kind);
		}
		AugmentService.clear(player);
		Companions.tick(player);
		check(helper, Companions.companion(player, Companions.Kind.BAT) == null, "dismissed with the augment");
		helper.succeed();
	}

	/** 침대가 없는 자리에서 몇 번이고 잘 수 있고, 잠든 시간은 매번 0부터 센다. */
	@GameTest
	public void vagabondSleepsWithoutBedRepeatedly(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, Mayhem.id("vagabond"), 1);
		for (int i = 0; i < 2; i++) {
			Vagabond.sleep(player);
			check(helper, player.isSleeping(), "asleep, try " + i);
			check(helper, player.getSleepTimer() == 0, "sleep timer starts at 0, try " + i + ": " + player.getSleepTimer());
			player.stopSleepInBed(false, true);
			check(helper, !player.isSleeping(), "awake again");
		}
		helper.succeed();
	}

	/** 점프 입력이 처리되는 tick에는 이미 땅을 떠나 있어도 발동한다. */
	@GameTest(maxTicks = 60)
	public void voidStepWorksAfterLeavingGround(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 2, 1.5)), 0F, 0F);
		AugmentService.giveAugment(player, Mayhem.id("void_step"), 1);
		player.setLastClientInput(new Input(false, false, false, false, false, true, false));
		player.setOnGround(true);
		Vec3 before = player.position();
		helper.runAfterDelay(3, () -> {
			player.setOnGround(false);
			player.setLastClientInput(new Input(false, false, false, false, true, true, false));
		});
		helper.runAfterDelay(6, () -> {
			check(helper, player.position().distanceTo(before) >= 2, "teleported " + player.position().distanceTo(before));
			player.setLastClientInput(Input.EMPTY);
			helper.succeed();
		});
	}

	@GameTest
	public void skillsWorkInLobbyButNotAfterBattleRoyale(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		GameState state = GameState.get(helper.getLevel().getServer());
		AugmentService.giveAugment(player, Mayhem.id("dash"), 1);
		state.reset();
		check(helper, !state.isPlaying() && state.allowsSkills(), "lobby allows skills");
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.OK, "dash in the lobby");
		SkillService.resetCooldowns(player);
		state.setBattleRoyale(true);
		state.start();
		state.end();
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.NOT_RUNNING, "stopped after a battle royale");
		state.reset();
		state.setBattleRoyale(false);
		helper.succeed();
	}

	@GameTest
	public void daggerBuff(GameTestHelper helper) {
		double[] values = new double[2];
		new ItemStack(ModItems.IRON_DAGGER).forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
			if (attribute.equals(Attributes.ATTACK_DAMAGE)) {
				values[0] += modifier.amount();
			} else if (attribute.equals(Attributes.ENTITY_INTERACTION_RANGE)) {
				values[1] += modifier.amount();
			}
		});
		check(helper, values[0] == 3 && values[1] == -0.5, "iron dagger: damage " + (1 + values[0]) + ", range " + values[1]);
		helper.succeed();
	}

	@GameTest
	public void tridentChargeSpeedAndDamage(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		check(helper, throwTrident(helper, player, 9) == null, "9 ticks is too short without the augment");
		AugmentService.giveAugment(player, Mayhem.id("trident_master"), 1);
		check(helper, throwTrident(helper, player, 7) == null, "7 ticks is still too short");
		ThrownTrident plain = throwTrident(helper, player, 8);
		check(helper, plain != null, "thrown after 8 ticks");
		check(helper, Math.abs(Sailor.throwDamage(plain, 8F) - 8F) < 0.01F, "no bonus: 8, got " + Sailor.throwDamage(plain, 8F));
		double speed = plain.getDeltaMovement().length();
		plain.discard();

		player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(5);
		player.getAttribute(ModAttributes.POSEIDON).setBaseValue(3);
		player.getAttribute(com.mayhem.combat.Archery.DAMAGE).setBaseValue(0.5);
		player.getAttribute(ModAttributes.TRIDENT_SPEED).setBaseValue(0.5);
		player.setOnGround(true);
		ThrownTrident boosted = throwTrident(helper, player, 10);
		check(helper, Math.abs(Sailor.throwDamage(boosted, 8F) - 18F) < 0.01F,
				"(8 + 4) x 1.5 = 18, got " + Sailor.throwDamage(boosted, 8F));
		check(helper, boosted.getDeltaMovement().length() > speed * 1.35, "50% faster: " + speed + " -> "
				+ boosted.getDeltaMovement().length());
		boosted.discard();
		helper.succeed();
	}

	/** 항해사 5단계: 던져서 한 번, 돌아오면서 한 번 맞는다. */
	@GameTest(maxTicks = 120)
	public void returningTridentHitsAgain(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		player.snapTo(helper.absoluteVec(new Vec3(1.5, 2, 1.5)), 0F, 0F);
		player.getAttribute(ModAttributes.CRIT_CHANCE).setBaseValue(0);
		player.getAttribute(ModAttributes.TRIDENT_RETURN).setBaseValue(1);
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 5), EntitySpawnReason.COMMAND);
		// 5% 확률로 나오는 아기 좀비는 작아서 삼지창이 머리 위로 지나간다
		zombie.setBaby(false);
		zombie.setNoAi(true);
		zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
		zombie.setHealth(200);
		zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.STONE_BUTTON));
		ThrownTrident trident = throwTrident(helper, player, 10);
		check(helper, trident != null, "thrown");
		helper.runAfterDelay(60, () -> {
			// 한 번 맞으면 치명타여도 12를 넘지 않는다
			float lost = 200 - zombie.getHealth();
			check(helper, lost > 12.5F, "hit on the way out and back, lost " + lost);
			zombie.discard();
			trident.discard();
			helper.succeed();
		});
	}

	@GameTest
	public void battleForgingGrowsWeapon(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		ItemStack sword = new ItemStack(Items.IRON_SWORD);
		sword.setDamageValue(100);
		player.setItemInHand(InteractionHand.MAIN_HAND, sword);
		Zombie first = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 3), EntitySpawnReason.COMMAND);
		first.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 1000F);
		check(helper, !sword.has(ModItems.FORGED_KILLS), "nothing without the augment");

		AugmentService.giveAugment(player, Mayhem.id("battle_forging"), 1);
		for (int i = 0; i < BattleForging.KILLS_PER_LEVEL; i++) {
			Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 3), EntitySpawnReason.COMMAND);
			zombie.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 1000F);
		}
		check(helper, BattleForging.level(sword) == 1, "level 1 after 8 kills, kills " + sword.get(ModItems.FORGED_KILLS));
		check(helper, sword.getDamageValue() == 100 - 8 * BattleForging.REPAIR, "repaired, damage " + sword.getDamageValue());
		double forged = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
		BattleForging.update(player);
		check(helper, Math.abs(forged - player.getAttributeValue(Attributes.ATTACK_DAMAGE) - BattleForging.ATTACK_PER_LEVEL) < 1.0E-6,
				"+0.5 attack only with the forged weapon");
		sword.set(ModItems.FORGED_KILLS, 10000);
		check(helper, BattleForging.level(sword) == BattleForging.MAX_LEVEL, "capped");
		helper.succeed();
	}

	/** 손에 든 충절 III 삼지창을 held tick 당겨 던진다. 던져지지 않았으면 null */
	private static ThrownTrident throwTrident(GameTestHelper helper, ServerPlayer player, int held) {
		ItemStack stack = new ItemStack(Items.TRIDENT);
		stack.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOYALTY), 3);
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		// mock 플레이어는 스스로 tick하지 않으므로 무기 능력치를 직접 반영시킨다
		player.doTick();
		check(helper, player.getAttributeValue(Attributes.ATTACK_DAMAGE) >= 9, "trident attack damage applied");
		player.startUsingItem(InteractionHand.MAIN_HAND);
		boolean thrown = stack.getItem().releaseUsing(stack, helper.getLevel(), player,
				stack.getItem().getUseDuration(stack, player) - held);
		if (!thrown) {
			return null;
		}
		AABB near = player.getBoundingBox().inflate(4);
		return helper.getLevel().getEntitiesOfClass(ThrownTrident.class, near, t -> t.getOwner() == player && !t.isRemoved())
				.stream().findFirst().orElse(null);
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
