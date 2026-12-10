package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.XpRules;
import com.mayhem.game.GameState;
import com.mayhem.monster.MonsterAugmentDefinition;
import com.mayhem.monster.MonsterAugments;
import com.mayhem.monster.MonsterRules;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.zombie.Zombie;

/** 몬스터 강화: 대상 필터(공용·그룹·고유), 위협도에 따른 스폰 시 적용, 제외 대상, 처치 보상. */
public class MonsterGameTests {
	private static final MonsterRules ALWAYS = new MonsterRules(true, 6000, 3, 1.0F, 5);

	@GameTest
	public void targetsFilterByGroupAndType(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		check(helper, MonsterAugments.lookup(server).listElements().count() == 8, "expected 8 temp monster augments");
		check(helper, eligible(server, EntityTypes.ZOMBIE, 1).equals(ids("toughened", "grave_strength", "pouncer")),
				"zombie: common + undead group, got " + eligible(server, EntityTypes.ZOMBIE, 1));
		check(helper, eligible(server, EntityTypes.SPIDER, 1).equals(ids("toughened", "skittering", "pouncer")),
				"spider: common + arthropod group");
		check(helper, eligible(server, EntityTypes.CREEPER, 1).equals(ids("toughened")), "creeper unique needs threat 2");
		check(helper, eligible(server, EntityTypes.CREEPER, 2).equals(ids("toughened", "bloated", "venomous", "enraged")), "creeper unique");
		check(helper, eligible(server, EntityTypes.SKELETON, 2).equals(ids("toughened", "grave_strength", "bone_plating", "venomous", "enraged")),
				"skeleton: common + undead + unique");
		check(helper, eligible(server, EntityTypes.ZOMBIE, 0).isEmpty(), "nothing at threat 0");
		helper.succeed();
	}

	@GameTest(maxTicks = 40)
	public void spawnAppliesByThreat(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		state.reset();
		state.start();
		state.setMonsterRules(ALWAYS);

		Zombie calm = spawn(helper, EntityTypes.ZOMBIE, 1);
		check(helper, MonsterAugments.applied(calm).isEmpty(), "threat 0 spawns plain mobs");

		state.setElapsedTicks(2L * ALWAYS.ticksPerThreat());
		check(helper, MonsterAugments.threat(server) == 2, "threat follows elapsed time");
		Zombie elite = spawn(helper, EntityTypes.ZOMBIE, 2);
		List<Identifier> applied = MonsterAugments.applied(elite);
		check(helper, applied.size() == 2 && Set.copyOf(applied).size() == 2
				&& eligible(server, EntityTypes.ZOMBIE, 2).containsAll(applied),
				"zombie at threat 2 gets 2 different eligible augments, got " + applied);
		check(helper, elite.getHealth() == elite.getMaxHealth(), "health filled, got " + elite.getHealth());
		check(helper, elite.hasCustomName() && elite.getCustomName().getString().startsWith("★★"), "elite name shown");

		Mob wither = spawn(helper, EntityTypes.WITHER, 3);
		check(helper, MonsterAugments.applied(wither).isEmpty(), "bosses are excluded");
		wither.discard();

		// 강화 몹 처치: 기본 10 + 강화 2개 × 5 (발전과제 경험치는 분리하기 위해 0)
		state.setXpRules(new XpRules(10, 3, 0, 50, 25));
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		elite.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 1000F);
		check(helper, AugmentService.data(player).xp() == 10 + 2 * 5,
				"elite kill bonus, got " + AugmentService.data(player).xp());

		// 배틀로얄에서는 몬스터 강화 없음
		state.reset();
		state.setBattleRoyale(true);
		state.start();
		state.setElapsedTicks(2L * ALWAYS.ticksPerThreat());
		Zombie royale = spawn(helper, EntityTypes.ZOMBIE, 4);
		check(helper, MonsterAugments.applied(royale).isEmpty(), "no monster augments in battle royale");

		state.reset();
		state.setBattleRoyale(false);
		state.setMonsterRules(MonsterRules.DEFAULT);
		state.setXpRules(XpRules.DEFAULT);
		helper.succeed();
	}

	@GameTest
	public void monsterSkillsTrigger(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		// 독: 강화 좀비가 때리면 중독
		Zombie venomous = spawn(helper, EntityTypes.ZOMBIE, 1);
		MonsterAugments.apply(venomous, List.of(Mayhem.id("venomous")));
		// mock 플레이어는 무적이라 맞지 않으므로 돼지를 대상으로 쓴다(언데드는 독 면역)
		var pig = helper.spawn(EntityTypes.PIG, new BlockPos(1, 2, 2), EntitySpawnReason.COMMAND);
		pig.hurtServer(helper.getLevel(), venomous.damageSources().mobAttack(venomous), 1F);
		check(helper, pig.hasEffect(net.minecraft.world.effect.MobEffects.POISON), "venom poisons on hit");

		// 광폭: 체력 40% 이하에서 맞으면 신속·힘, 쿨다운 동안 재발동 없음
		// (같은 tick 연속 타격은 바닐라가 거부하므로 트리거를 직접 호출. 피해 이벤트 연결은 위 독 테스트가 검증)
		Zombie enraged = spawn(helper, EntityTypes.ZOMBIE, 2);
		MonsterAugments.apply(enraged, List.of(Mayhem.id("enraged")));
		var low = com.mayhem.augment.effect.TriggerEffect.Event.LOW_HEALTH;
		com.mayhem.monster.MonsterSkills.fire(enraged, low, player);
		check(helper, !enraged.hasEffect(net.minecraft.world.effect.MobEffects.SPEED), "no enrage above threshold");
		enraged.setHealth(6F);
		com.mayhem.monster.MonsterSkills.fire(enraged, low, player);
		check(helper, enraged.hasEffect(net.minecraft.world.effect.MobEffects.SPEED)
				&& enraged.hasEffect(net.minecraft.world.effect.MobEffects.STRENGTH), "enrage at low health");
		enraged.removeAllEffects();
		com.mayhem.monster.MonsterSkills.fire(enraged, low, player);
		check(helper, !enraged.hasEffect(net.minecraft.world.effect.MobEffects.SPEED), "enrage cooldown");

		// 도약: 4~12칸 거리의 대상에게 뛰어든다
		var pounce = com.mayhem.monster.MonsterSkills.get("pounce");
		Zombie pouncer = spawn(helper, EntityTypes.ZOMBIE, 3);
		player.teleportTo(pouncer.getX() + 7, pouncer.getY(), pouncer.getZ());
		pouncer.setOnGround(true);
		check(helper, pounce != null && pounce.run(pouncer, 1F, player) && pouncer.getDeltaMovement().x > 0.3
				&& pouncer.getDeltaMovement().y > 0.3, "pounce leaps toward target");
		player.teleportTo(pouncer.getX() + 2, pouncer.getY(), pouncer.getZ());
		check(helper, !pounce.run(pouncer, 1F, player), "no pounce when too close");
		helper.succeed();
	}

	private static <T extends Mob> T spawn(GameTestHelper helper, EntityType<T> type, int x) {
		return helper.spawn(type, new BlockPos(x, 2, 1), EntitySpawnReason.COMMAND);
	}

	private static Set<Identifier> eligible(MinecraftServer server, EntityType<?> type, int threat) {
		return MonsterAugments.lookup(server).listElements()
				.filter(h -> h.value().appliesTo(type, threat))
				.map(h -> h.key().identifier()).collect(Collectors.toSet());
	}

	private static Set<Identifier> ids(String... paths) {
		return java.util.Arrays.stream(paths).map(Mayhem::id).collect(Collectors.toSet());
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
