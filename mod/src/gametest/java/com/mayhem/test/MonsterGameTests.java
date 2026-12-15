package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.game.GameState;
import com.mayhem.monster.MonsterAugments;
import com.mayhem.monster.MonsterDraft;
import com.mayhem.monster.Elites;
import com.mayhem.monster.MonsterFaction;
import com.mayhem.monster.MonsterFactionApply;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.XpRules;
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
		check(helper, MonsterGroup.groupOf(server, EntityTypes.HUSK).equals(Optional.of(Mayhem.id("undead"))), "husk -> undead");
		check(helper, MonsterGroup.groupOf(server, EntityTypes.STRAY).equals(Optional.of(Mayhem.id("undead"))), "stray -> undead");
		check(helper, MonsterGroup.groupOf(server, EntityTypes.CAVE_SPIDER).equals(Optional.of(Mayhem.id("creature"))),
				"cave spider -> creature");
		check(helper, MonsterGroup.groupOf(server, EntityTypes.CREEPER).equals(Optional.of(Mayhem.id("creature"))), "creeper -> creature");
		check(helper, MonsterGroup.groupOf(server, EntityTypes.ZOMBIFIED_PIGLIN).equals(Optional.of(Mayhem.id("nether"))),
				"zombified piglin -> nether (order wins over undead)");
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
		Identifier zombie = Mayhem.id("undead");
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
		faction.addOwned(Mayhem.id("undead"), Mayhem.id("grave_strength"));
		faction.seal(Mayhem.id("undead"), Mayhem.id("relentless"));
		faction.recordRound(100, 5);
		state.reset();
		state.start();
		MonsterFaction fresh = MonsterFaction.get(server);
		check(helper, fresh.owned(Mayhem.id("undead")).isEmpty() && fresh.sealed(Mayhem.id("undead")).isEmpty()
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
		Identifier creeper = Mayhem.id("creature");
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
		Identifier zombie = Mayhem.id("undead");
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

	@GameTest(maxTicks = 40)
	public void factionAugmentsApplyToMobs(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		MonsterFaction faction = freshFaction(server);
		var maxHealth = net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH;
		var attack = net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE;

		// 새로 스폰한 몹: 공용 증강
		faction.addOwned(MonsterGroup.ALL, Mayhem.id("toughened"));
		Zombie spawned = spawn(helper, EntityTypes.ZOMBIE, 1);
		check(helper, MonsterFactionApply.augments(spawned).contains(Mayhem.id("toughened"))
				&& spawned.getMaxHealth() == 26 && spawned.getHealth() == 26, "spawned mob gets faction augments, max " + spawned.getMaxHealth());

		// 이미 있던 몹도 뽑기 뒤 바로 반영
		faction.addOwned(Mayhem.id("undead"), Mayhem.id("grave_strength"));
		MonsterFactionApply.syncLoaded(server);
		check(helper, spawned.getAttributeValue(attack) == 5, "live mob updates, attack " + spawned.getAttributeValue(attack));

		// 여러 번 맞춰도 모디파이어는 하나
		MonsterFactionApply.sync(spawned);
		MonsterFactionApply.sync(spawned);
		long ours = spawned.getAttribute(maxHealth).getModifiers().stream()
				.filter(m -> m.id().getPath().startsWith("monster")).count();
		check(helper, ours == 1, "no duplicate modifiers, got " + ours);

		// 단련 2중첩 = 최대 체력 ×1.2 (바닐라 ADD_MULTIPLIED_BASE는 더하기 모디파이어 뒤 값에 곱한다)
		faction.addForge(MonsterGroup.ALL);
		faction.addForge(MonsterGroup.ALL);
		MonsterFactionApply.sync(spawned);
		check(helper, Math.abs(spawned.getMaxHealth() - 26 * 1.2F) < 0.01, "forge stacks, max " + spawned.getMaxHealth());

		// 보스는 대상 아님
		Mob wither = spawn(helper, EntityTypes.WITHER, 3);
		check(helper, !wither.hasAttached(MonsterFactionApply.MARK), "bosses untouched");
		wither.discard();

		// 처치 경험치 = 기본 + 라운드 수 × 1 (발전과제 경험치는 0으로)
		faction.recordRound(0, 5);
		faction.recordRound(0, 8);
		faction.recordRound(0, 12);
		state.setXpRules(new XpRules(10, 3, 0, 50, 25));
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		Zombie victim = spawn(helper, EntityTypes.ZOMBIE, 2);
		victim.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 1000F);
		check(helper, AugmentService.data(player).xp() == 10 + 3, "kill xp uses rounds, got " + AugmentService.data(player).xp());
		state.setXpRules(XpRules.DEFAULT);
		freshFaction(server);
		state.reset();
		helper.succeed();
	}

	@GameTest
	public void legacyEliteMobIsCleaned(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		freshFaction(server);
		Zombie legacy = spawn(helper, EntityTypes.ZOMBIE, 1);
		legacy.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).addOrReplacePermanentModifier(
				new net.minecraft.world.entity.ai.attributes.AttributeModifier(Mayhem.id("monster/mayhem/toughened/0"), 6,
						net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
		legacy.setAttached(MonsterAugments.APPLIED, List.of(Mayhem.id("toughened")));
		legacy.setCustomName(net.minecraft.network.chat.Component.literal("★ Zombie"));
		MonsterFactionApply.sync(legacy);
		check(helper, legacy.getMaxHealth() == 20 && !legacy.hasAttached(MonsterAugments.APPLIED) && !legacy.hasCustomName(),
				"legacy modifiers, record and star name removed");
		state.reset();
		helper.succeed();
	}

	@GameTest
	public void eliteComposition(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		MonsterFaction faction = freshFaction(server);
		Identifier zombie = Mayhem.id("undead");
		List<Identifier> pool = augmentsOf(server, zombie);
		check(helper, pool.size() >= 3, "undead group has 3+ augments, got " + pool);
		Elites.Elite elite = Elites.compose(server, zombie, helper.getLevel().getRandom());
		check(helper, elite.extra().size() == 2 && pool.containsAll(elite.extra()) && elite.forgeExtra() == 0,
				"two unowned extras " + elite);
		pool.subList(0, pool.size() - 1).forEach(id -> faction.addOwned(zombie, id));
		Elites.Elite short1 = Elites.compose(server, zombie, helper.getLevel().getRandom());
		check(helper, short1.extra().equals(List.of(pool.getLast())) && short1.forgeExtra() == 2, "one extra + forge 2, got " + short1);
		freshFaction(server);
		state.reset();
		helper.succeed();
	}

	@GameTest
	public void eliteKillSealsGroupOnly(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		MonsterFaction faction = freshFaction(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		int tokens = AugmentService.data(player).tokens();
		int fragments = AugmentService.data(player).fragments();
		int level = AugmentService.data(player).level();
		Mob elite = spawnElite(helper);
		List<Identifier> extra = elite.getAttached(Elites.ELITE).extra();
		check(helper, elite.getMaxHealth() >= 60, "elite health tripled, got " + elite.getMaxHealth());
		elite.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 10000F);
		check(helper, faction.sealed(Mayhem.id("undead")).containsAll(extra) && !extra.isEmpty(), "extras sealed in undead group");
		check(helper, faction.sealed(Mayhem.id("creature")).isEmpty() && faction.sealed(MonsterGroup.ALL).isEmpty(), "other groups untouched");
		// 처치로 바닐라 발전과제 경험치가 들어와 레벨이 오를 수 있다(레벨업 선택권은 따로 센다)
		int levelUps = AugmentService.data(player).level() - level;
		check(helper, AugmentService.data(player).tokens() == tokens + 1 + levelUps, "killer gets a token: " + tokens + " -> " + AugmentService.data(player).tokens());
		check(helper, AugmentService.data(player).fragments() == fragments + 3, "killer gets 3 fragments");
		check(helper, player.getAdvancements().getOrStartProgress(server.getAdvancements()
				.get(com.mayhem.augment.ModAdvancements.ELITE_HUNTER)).isDone(), "elite hunter advancement");
		freshFaction(server);
		state.reset();
		helper.succeed();
	}

	@GameTest
	public void eliteSealSkipsOwned(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		MonsterFaction faction = freshFaction(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		Mob elite = spawnElite(helper);
		List<Identifier> extra = elite.getAttached(Elites.ELITE).extra();
		faction.addOwned(Mayhem.id("undead"), extra.get(0));
		elite.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 10000F);
		check(helper, faction.sealed(Mayhem.id("undead")).equals(java.util.Set.of(extra.get(1))), "only unowned extra sealed");
		freshFaction(server);
		state.reset();
		helper.succeed();
	}

	@GameTest
	public void eliteWithoutPlayerCreditDoesNotSeal(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		MonsterFaction faction = freshFaction(server);
		Mob elite = spawnElite(helper);
		elite.hurtServer(helper.getLevel(), helper.getLevel().damageSources().genericKill(), 10000F);
		check(helper, elite.isDeadOrDying() && faction.sealed(Mayhem.id("undead")).isEmpty(), "no seal without a player");
		freshFaction(server);
		state.reset();
		helper.succeed();
	}

	@GameTest
	public void elitesRemovedOnNewGame(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		freshFaction(server);
		Mob elite = spawnElite(helper);
		check(helper, Elites.isElite(elite), "elite spawned");
		state.reset();
		state.start();
		Elites.update(server);
		check(helper, elite.isRemoved(), "elite of an old game removed");
		state.reset();
		helper.succeed();
	}

	private static Mob spawnElite(GameTestHelper helper) {
		MonsterFaction faction = MonsterFaction.get(helper.getLevel().getServer());
		faction.recordRound(0, 5);
		Mob elite = Elites.spawn(helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 1)), Mayhem.id("undead"), EntityTypes.ZOMBIE);
		if (elite == null) {
			throw helper.assertionException("elite not spawned");
		}
		return elite;
	}

	@GameTest
	public void factionTabVisibility(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		state.reset();
		state.setBattleRoyale(false);
		check(helper, com.mayhem.network.MonsterFactionPayload.of(server).visible(), "wild lobby shows the monster tab");
		state.setBattleRoyale(true);
		check(helper, !com.mayhem.network.MonsterFactionPayload.of(server).visible(), "battle royale hides it");
		state.setBattleRoyale(false);
		helper.succeed();
	}

	@GameTest
	public void stateChangeClearsLoadedMobs(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		MonsterFaction faction = freshFaction(server);
		faction.addOwned(MonsterGroup.ALL, Mayhem.id("toughened"));
		Zombie zombie = spawn(helper, EntityTypes.ZOMBIE, 1);
		MonsterDraft.checkChanges(server);
		check(helper, zombie.getMaxHealth() == 26, "faction applied while playing, max " + zombie.getMaxHealth());
		// 대기실로 돌아가면(진영 꺼짐) 1초 확인에서 이미 있던 몹의 진영 효과를 뗀다
		state.reset();
		MonsterDraft.checkChanges(server);
		check(helper, zombie.getMaxHealth() == 20, "lobby clears loaded mob, max " + zombie.getMaxHealth());
		helper.succeed();
	}

	@GameTest
	public void eliteSpotFitsBody(GameTestHelper helper) {
		BlockPos floor = helper.absolutePos(new BlockPos(1, 1, 1));
		var level = helper.getLevel();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				level.setBlockAndUpdate(floor.offset(dx, 0, dz), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
				level.setBlockAndUpdate(floor.offset(dx, 3, dz), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
			}
		}
		BlockPos spot = floor.above();
		// 햇빛 판정이 천장을 반영하도록 조명이 갱신된 뒤에 본다
		helper.runAfterDelay(5, () -> {
			check(helper, com.mayhem.monster.Elites.fits(level, spot, EntityTypes.ZOMBIE), "zombie fits a 2-high gap");
			check(helper, !com.mayhem.monster.Elites.fits(level, spot, EntityTypes.ENDERMAN), "enderman does not fit a 2-high gap");
			helper.succeed();
		});
	}

	@GameTest
	public void orphanModifiersRemoved(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		freshFaction(server);
		Zombie zombie = spawn(helper, EntityTypes.ZOMBIE, 1);
		// 데이터팩에서 사라진 증강이 남긴 영구 모디파이어
		zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).addOrReplacePermanentModifier(
				new net.minecraft.world.entity.ai.attributes.AttributeModifier(Mayhem.id("monster/mayhem/removed_augment/0"), 5,
						net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
		MonsterFactionApply.sync(zombie);
		check(helper, zombie.getMaxHealth() == 20, "orphan faction modifier removed, max " + zombie.getMaxHealth());
		helper.succeed();
	}

	@GameTest
	public void ticksToNextDraw(GameTestHelper helper) {
		MonsterRules rules = MonsterRules.DEFAULT;
		check(helper, MonsterDraft.ticksToNext(rules, 5, 3, 2000, 0) == 10000, "threshold met: waits for min interval");
		check(helper, MonsterDraft.ticksToNext(rules, 1, 3, 2000, 0) == 34000, "below threshold: waits for floor");
		check(helper, MonsterDraft.ticksToNext(rules, 1, 3, 40000, 0) == 0, "overdue: 0");
		helper.succeed();
	}

	@GameTest
	public void staleEliteDiscardedOnLoad(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		Mob elite = spawnElite(helper);
		Elites.Elite data = elite.getAttached(Elites.ELITE);
		elite.setAttached(Elites.ELITE, new Elites.Elite(data.group(), data.extra(), data.forgeExtra(), data.gameId(),
				state.elapsedTicks() - 1));
		Elites.onLoad(elite);
		check(helper, elite.isRemoved(), "expired elite reloaded from disk is removed silently");
		helper.succeed();
	}

	@GameTest
	public void monsterAugmentContentValid(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		java.util.Map<Identifier, Integer> perGroup = new java.util.HashMap<>();
		MonsterAugments.lookup(server).listElements().forEach(h -> {
			if (!h.key().identifier().getNamespace().equals(Mayhem.MOD_ID)) {
				return;
			}
			perGroup.merge(h.value().group(), 1, Integer::sum);
			for (var effect : h.value().effects()) {
				String skill = effect instanceof com.mayhem.augment.effect.TriggerEffect trigger ? trigger.skill()
						: effect instanceof com.mayhem.augment.effect.ActiveEffect active ? active.skill() : null;
				check(helper, skill == null || com.mayhem.monster.MonsterSkills.get(skill) != null,
						h.key().identifier() + " uses unknown skill " + skill);
			}
		});
		for (Identifier group : MonsterGroup.ordered(server)) {
			check(helper, perGroup.getOrDefault(group, 0) >= 20, group + " has 20 augments, got " + perGroup.get(group));
		}
		helper.succeed();
	}

	@GameTest
	public void undyingSurvivesOnce(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		MonsterFaction faction = freshFaction(server);
		faction.addOwned(MonsterGroup.ALL, Mayhem.id("undying"));
		Zombie zombie = spawn(helper, EntityTypes.ZOMBIE, 1);
		var damage = helper.getLevel().damageSources().generic();
		zombie.hurtServer(helper.getLevel(), damage, 1000);
		check(helper, zombie.isAlive() && Math.abs(zombie.getHealth() - zombie.getMaxHealth() * 0.4F) < 0.01,
				"first death prevented at 40%, health " + zombie.getHealth());
		// 바닐라 무적 시간에는 직전보다 큰 피해만 들어간다
		zombie.hurtServer(helper.getLevel(), damage, 5000);
		check(helper, !zombie.isAlive(), "second death goes through");
		helper.succeed();
	}

	private static GameState running(MinecraftServer server) {
		GameState state = GameState.get(server);
		state.reset();
		state.setBattleRoyale(false);
		state.start();
		return state;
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
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		MonsterFaction faction = freshFaction(server);
		faction.addOwned(MonsterGroup.ALL, Mayhem.id("venomous"));
		faction.addOwned(MonsterGroup.ALL, Mayhem.id("enraged"));
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		// 독: 강화 좀비가 때리면 중독
		Zombie venomous = spawn(helper, EntityTypes.ZOMBIE, 1);
		// mock 플레이어는 무적이라 맞지 않으므로 돼지를 대상으로 쓴다(언데드는 독 면역)
		var pig = helper.spawn(EntityTypes.PIG, new BlockPos(1, 2, 2), EntitySpawnReason.COMMAND);
		pig.hurtServer(helper.getLevel(), venomous.damageSources().mobAttack(venomous), 1F);
		check(helper, pig.hasEffect(net.minecraft.world.effect.MobEffects.POISON), "venom poisons on hit");

		// 광폭: 체력 40% 이하에서 맞으면 신속·힘, 쿨다운 동안 재발동 없음
		// (같은 tick 연속 타격은 바닐라가 거부하므로 트리거를 직접 호출. 피해 이벤트 연결은 위 독 테스트가 검증)
		Zombie enraged = spawn(helper, EntityTypes.ZOMBIE, 2);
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
		freshFaction(server);
		state.reset();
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
