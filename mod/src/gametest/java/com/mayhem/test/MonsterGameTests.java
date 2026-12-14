package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.game.GameState;
import com.mayhem.monster.MonsterAugments;
import com.mayhem.monster.MonsterDraft;
import com.mayhem.monster.MonsterFaction;
import com.mayhem.monster.MonsterRules;
import com.mayhem.monster.MonsterGroup;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.zombie.Zombie;

/** 몬스터 진영 증강: 그룹, 뽑기, 몹 적용, 정예, 몬스터 스킬. */
public class MonsterGameTests {
	@GameTest
	public void groupsResolve(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		check(helper, MonsterGroup.groupOf(server, EntityTypes.HUSK).equals(Optional.of(Mayhem.id("zombie"))), "husk -> zombie");
		check(helper, MonsterGroup.groupOf(server, EntityTypes.STRAY).equals(Optional.of(Mayhem.id("skeleton"))), "stray -> skeleton");
		check(helper, MonsterGroup.groupOf(server, EntityTypes.CAVE_SPIDER).equals(Optional.of(Mayhem.id("spider"))),
				"cave spider -> spider");
		check(helper, MonsterGroup.groupOf(server, EntityTypes.ZOMBIFIED_PIGLIN).equals(Optional.of(Mayhem.id("nether"))),
				"zombified piglin -> nether (order wins over zombie)");
		check(helper, MonsterGroup.groupOf(server, EntityTypes.PIG).isEmpty(), "pig has no group");
		var groups = MonsterGroup.lookup(server);
		Map<Identifier, Long> perGroup = MonsterAugments.lookup(server).listElements()
				.collect(Collectors.groupingBy(h -> h.value().group(), Collectors.counting()));
		check(helper, perGroup.keySet().stream().allMatch(g -> groups.get(ResourceKey.create(MonsterGroup.KEY, g)).isPresent()),
				"every augment names an existing group: " + perGroup.keySet());
		groups.listElements().forEach(g -> {
			Identifier id = g.key().identifier();
			long count = perGroup.getOrDefault(id, 0L);
			check(helper, id.equals(MonsterGroup.ALL) ? count >= 4 : count >= 2, id + " has " + count + " augments");
		});
		helper.succeed();
	}

	@GameTest
	public void factionStateRoundTrips(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		MonsterFaction faction = MonsterFaction.get(server);
		int before = faction.version();
		Identifier zombie = Mayhem.id("zombie");
		faction.addOwned(zombie, Mayhem.id("grave_strength"));
		faction.addForge(zombie);
		faction.seal(zombie, Mayhem.id("relentless"));
		faction.recordRound(1200, 5);
		check(helper, faction.version() > before, "version grows on change");
		var tag = MonsterFaction.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, faction).getOrThrow();
		MonsterFaction copy = MonsterFaction.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, tag).getOrThrow();
		check(helper, copy.owned(zombie).equals(faction.owned(zombie)) && copy.forge(zombie) == faction.forge(zombie)
				&& copy.sealed(zombie).equals(faction.sealed(zombie)) && copy.rounds() == faction.rounds()
				&& copy.nextThreshold() == 5 && copy.lastRoundTick() == 1200 && copy.version() == faction.version(),
				"codec round trip");
		helper.succeed();
	}

	@GameTest
	public void factionResetsOnNewGame(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		MonsterFaction faction = MonsterFaction.get(server);
		faction.addOwned(Mayhem.id("zombie"), Mayhem.id("grave_strength"));
		faction.seal(Mayhem.id("zombie"), Mayhem.id("relentless"));
		faction.recordRound(100, 5);
		state.reset();
		state.start();
		MonsterFaction fresh = MonsterFaction.get(server);
		check(helper, fresh.owned(Mayhem.id("zombie")).isEmpty() && fresh.sealed(Mayhem.id("zombie")).isEmpty()
				&& fresh.rounds() == 0 && fresh.nextThreshold() == state.monsterRules().firstThreshold(), "new game clears faction");
		state.reset();
		helper.succeed();
	}

	@GameTest
	public void draftDueRules(GameTestHelper helper) {
		MonsterRules rules = MonsterRules.DEFAULT;
		check(helper, MonsterDraft.due(rules, 3, 3, 12000, 0), "threshold reached after min interval");
		check(helper, !MonsterDraft.due(rules, 3, 3, 11999, 0), "min interval blocks");
		check(helper, MonsterDraft.due(rules, 0, 3, 36000, 0), "floor time draws anyway");
		check(helper, !MonsterDraft.due(rules, 0, 3, 35999, 0), "below floor and threshold");
		helper.succeed();
	}

	@GameTest
	public void draftRoundOnePerGroup(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		MonsterFaction faction = freshFaction(server);
		List<MonsterDraft.Result> results = MonsterDraft.drawRound(server);
		List<Identifier> groups = MonsterGroup.ordered(server);
		check(helper, results.size() == groups.size(), "one result per group, got " + results.size());
		for (MonsterDraft.Result r : results) {
			check(helper, !r.forge() && r.cards().size() <= 3 && r.cards().size() >= 1
					&& faction.owned(r.group()).equals(List.of(r.cards().get(r.chosen()))), "group " + r.group() + " drew " + r);
		}
		check(helper, faction.rounds() == 1 && faction.nextThreshold() == 5, "round recorded, next threshold 5");
		helper.succeed();
	}

	@GameTest
	public void exhaustedGroupForges(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		MonsterFaction faction = freshFaction(server);
		Identifier creeper = Mayhem.id("creeper");
		augmentsOf(server, creeper).forEach(id -> faction.addOwned(creeper, id));
		MonsterDraft.Result result = MonsterDraft.drawRound(server).stream().filter(r -> r.group().equals(creeper))
				.findFirst().orElseThrow();
		check(helper, result.forge() && result.cards().isEmpty() && faction.forge(creeper) == 1, "creeper forges, got " + result);
		helper.succeed();
	}

	@GameTest
	public void sealedNeverDrawn(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		MonsterFaction faction = freshFaction(server);
		Identifier zombie = Mayhem.id("zombie");
		List<Identifier> all = augmentsOf(server, zombie);
		all.subList(1, all.size()).forEach(id -> faction.seal(zombie, id));
		MonsterDraft.drawRound(server);
		check(helper, faction.owned(zombie).equals(List.of(all.get(0))), "only unsealed drawn, got " + faction.owned(zombie));
		helper.succeed();
	}

	@GameTest
	public void noDraftOutsidePlay(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		state.reset();
		helper.makeMockServerPlayerInLevel();
		MonsterFaction faction = MonsterFaction.get(server);
		int rounds = faction.rounds();
		state.setElapsedTicks(state.monsterRules().floorTicks() * 2L);
		MonsterDraft.tryDraw(server);
		check(helper, MonsterFaction.get(server).rounds() == rounds, "lobby never drafts");
		helper.succeed();
	}

	private static MonsterFaction freshFaction(MinecraftServer server) {
		MonsterFaction faction = MonsterFaction.get(server);
		faction.resetFor(faction.gameId(), GameState.get(server).monsterRules().firstThreshold());
		return faction;
	}

	private static List<Identifier> augmentsOf(MinecraftServer server, Identifier group) {
		return MonsterAugments.lookup(server).listElements().filter(h -> h.value().group().equals(group))
				.map(h -> h.key().identifier()).sorted(java.util.Comparator.comparing(Identifier::toString)).toList();
	}

	@GameTest
	public void monsterSkillsTrigger(GameTestHelper helper) {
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

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
