package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.MobXp;
import com.mayhem.augment.ModAdvancements;
import com.mayhem.augment.XpRules;
import com.mayhem.game.GameState;
import com.mayhem.mining.PlacedOres;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** 증강 경험치 경로: 광석별 값·설치 광석 제외·피스톤, 몹 체력 비례·자연 스폰, 도전 발전과제, 시작 선택권, 모드 발전과제. */
public class XpSourceGameTests {
	/** 발전과제 경험치 0: 처치·채굴 때 함께 달성되는 바닐라 발전과제가 값을 흔들지 않게 */
	private static final XpRules NO_ADVANCEMENT = new XpRules(10, 3, 0, 50, 25, 15, 2, 0, 1);

	@GameTest
	public void oreXpPerType(GameTestHelper helper) {
		ServerPlayer player = start(helper, NO_ADVANCEMENT);
		check(helper, mine(helper, player, Blocks.COAL_ORE) == 1, "coal 1");
		check(helper, mine(helper, player, Blocks.COPPER_ORE) == 1, "copper 1");
		check(helper, mine(helper, player, Blocks.IRON_ORE) == 2, "iron 2");
		check(helper, mine(helper, player, Blocks.REDSTONE_ORE) == 2, "redstone 2");
		check(helper, mine(helper, player, Blocks.LAPIS_ORE) == 2, "lapis 2");
		check(helper, mine(helper, player, Blocks.GOLD_ORE) == 3, "gold 3");
		check(helper, mine(helper, player, Blocks.NETHER_GOLD_ORE) == 1, "nether gold 1 (id beats tag)");
		check(helper, mine(helper, player, Blocks.NETHER_QUARTZ_ORE) == 1, "quartz 1");
		check(helper, mine(helper, player, Blocks.DIAMOND_ORE) == 4, "diamond 4");
		check(helper, mine(helper, player, Blocks.DEEPSLATE_DIAMOND_ORE) == 4, "deepslate diamond same");
		check(helper, mine(helper, player, Blocks.DEEPSLATE_EMERALD_ORE) == 5, "deepslate emerald 5");
		check(helper, mine(helper, player, Blocks.ANCIENT_DEBRIS) == 10, "ancient debris 10");
		check(helper, mine(helper, player, Blocks.STONE) == 0, "stone 0");
		finish(helper, player);
	}

	@GameTest
	public void placedOreGivesNoXp(GameTestHelper helper) {
		ServerPlayer player = start(helper, NO_ADVANCEMENT);
		// 놓을 자리에 플레이어가 겹치지 않게 비켜 세운다
		player.setPos(helper.absoluteVec(new Vec3(5.5, 2, 5.5)));
		for (var item : new BlockItem[] {(BlockItem) Items.ANCIENT_DEBRIS, (BlockItem) Items.DIAMOND_ORE}) {
			BlockPos pos = new BlockPos(1, 2, 1);
			helper.setBlock(pos, Blocks.AIR);
			// 클릭한 블록이 공기면 그 자리를 대체해 버리므로 받침을 놓는다
			helper.setBlock(pos.below(), Blocks.STONE);
			BlockPos below = helper.absolutePos(pos.below());
			ItemStack stack = new ItemStack(item);
			player.setItemInHand(InteractionHand.MAIN_HAND, stack);
			var result = item.place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack,
					new BlockHitResult(Vec3.atCenterOf(below), Direction.UP, below, false)));
			check(helper, result.consumesAction(), "place " + item + " -> " + result);
			helper.assertBlockPresent(item.getBlock(), pos);
			check(helper, PlacedOres.isPlaced(helper.getLevel(), helper.absolutePos(pos)), "placed ore recorded");
			int before = AugmentService.data(player).xp();
			player.gameMode.destroyBlock(helper.absolutePos(pos));
			check(helper, AugmentService.data(player).xp() == before, "placed " + item + " gives no xp");
			check(helper, !PlacedOres.isPlaced(helper.getLevel(), helper.absolutePos(pos)), "record removed after mining");
		}
		finish(helper, player);
	}

	@GameTest
	public void pistonCarriesPlacedOre(GameTestHelper helper) {
		ServerPlayer player = start(helper, NO_ADVANCEMENT);
		BlockPos piston = new BlockPos(1, 2, 1);
		BlockPos ore = piston.east();
		helper.setBlock(piston, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.EAST));
		helper.setBlock(ore, Blocks.DIAMOND_ORE);
		PlacedOres.onPlaced(helper.getLevel(), helper.absolutePos(ore), helper.getBlockState(ore));
		helper.setBlock(piston.west(), Blocks.REDSTONE_BLOCK);
		BlockPos moved = ore.east();
		helper.succeedWhen(() -> {
			helper.assertBlockPresent(Blocks.DIAMOND_ORE, moved);
			if (!PlacedOres.isPlaced(helper.getLevel(), helper.absolutePos(moved))
					|| PlacedOres.isPlaced(helper.getLevel(), helper.absolutePos(ore))) {
				helper.fail("record did not move with the piston");
			}
			int before = AugmentService.data(player).xp();
			player.gameMode.destroyBlock(helper.absolutePos(moved));
			if (AugmentService.data(player).xp() != before) {
				helper.fail("pushed placed ore still gives xp");
			}
			AugmentService.clear(player);
		});
	}

	@GameTest
	public void mobXpScalesWithHealth(GameTestHelper helper) {
		ServerPlayer player = start(helper, NO_ADVANCEMENT);
		check(helper, kill(helper, player, EntityTypes.ZOMBIE, null) == 10, "zombie 20hp -> 10");
		check(helper, kill(helper, player, EntityTypes.SPIDER, null) == 8, "spider 16hp -> 8");
		check(helper, kill(helper, player, EntityTypes.ENDERMAN, null) == 20, "enderman 40hp -> 20");
		// 평화·중립: 자연 스폰만, 체력 20당 2(최소 1)
		check(helper, kill(helper, player, EntityTypes.COW, null) == 0, "spawned (not natural) cow 0");
		check(helper, kill(helper, player, EntityTypes.COW, EntitySpawnReason.BREEDING) == 0, "bred cow 0");
		check(helper, kill(helper, player, EntityTypes.COW, EntitySpawnReason.NATURAL) == 1, "natural cow 10hp -> 1");
		check(helper, kill(helper, player, EntityTypes.CHICKEN, EntitySpawnReason.CHUNK_GENERATION) == 1, "chicken min 1");
		check(helper, kill(helper, player, EntityTypes.IRON_GOLEM, EntitySpawnReason.MOB_SUMMONED) == 0, "summoned golem 0");
		check(helper, kill(helper, player, EntityTypes.IRON_GOLEM, EntitySpawnReason.STRUCTURE) == 10, "village golem 100hp -> 10");
		check(helper, MobXp.formula(500, 10) == 250 && MobXp.formula(4, 0) == 0, "formula");
		finish(helper, player);
	}

	@GameTest
	public void challengeAdvancementGivesMore(GameTestHelper helper) {
		ServerPlayer player = start(helper, XpRules.DEFAULT);
		MinecraftServer server = helper.getLevel().getServer();
		int before = AugmentService.data(player).xp();
		awardAll(server, player, Identifier.withDefaultNamespace("nether/all_potions"));
		int challenge = AugmentService.data(player).xp() - before;
		check(helper, challenge == XpRules.DEFAULT.advancementChallenge(), "challenge advancement 100, got " + challenge);
		before = AugmentService.data(player).xp();
		awardAll(server, player, Identifier.withDefaultNamespace("story/mine_stone"));
		check(helper, AugmentService.data(player).xp() - before == XpRules.DEFAULT.advancement(), "task advancement 25");
		finish(helper, player);
	}

	@GameTest
	public void startTokensGranted(GameTestHelper helper) {
		ServerPlayer player = start(helper, XpRules.DEFAULT);
		// mock 플레이어는 진행 중 접속으로 이미 시작 선택권을 받았다(늦은 합류)
		int joined = AugmentService.data(player).tokens();
		check(helper, joined == 1, "late join got a start token, got " + joined);
		AugmentService.grantStartTokens(player);
		check(helper, AugmentService.data(player).tokens() == 2, "one start token");
		GameState.get(helper.getLevel().getServer()).setXpRules(new XpRules(10, 3, 25, 50, 25, 15, 2, 100, 0));
		AugmentService.grantStartTokens(player);
		check(helper, AugmentService.data(player).tokens() == 2, "zero start tokens gives nothing");
		finish(helper, player);
	}

	@GameTest
	public void modAdvancementsAwarded(GameTestHelper helper) {
		ServerPlayer player = start(helper, XpRules.DEFAULT);
		MinecraftServer server = helper.getLevel().getServer();
		AugmentService.giveAugment(player, Mayhem.id("long_reach"), 1);
		check(helper, !done(server, player, ModAdvancements.MINER_SYNERGY), "one miner augment: synergy not active");
		AugmentService.giveAugment(player, Mayhem.id("steady_pick"), 1);
		check(helper, done(server, player, ModAdvancements.MINER_SYNERGY), "miner synergy advancement");
		check(helper, !done(server, player, ModAdvancements.DIAMOND_AUGMENT), "no diamond yet");
		AugmentService.giveAugment(player, Mayhem.id("colossus"), 1);
		check(helper, done(server, player, ModAdvancements.DIAMOND_AUGMENT), "diamond augment advancement");
		int before = AugmentService.data(player).xp();
		AugmentService.giveAugment(player, Identifier.fromNamespaceAndPath("mayhem_test", "emerald_collect"), 1);
		check(helper, done(server, player, ModAdvancements.EMERALD_AUGMENT), "emerald augment advancement");
		check(helper, AugmentService.data(player).xp() - before == XpRules.DEFAULT.advancementChallenge(),
				"emerald advancement is a challenge (100)");
		finish(helper, player);
	}

	@GameTest
	public void synergyAdvancementsAwarded(GameTestHelper helper) {
		ServerPlayer player = start(helper, NO_ADVANCEMENT);
		MinecraftServer server = helper.getLevel().getServer();
		check(helper, !done(server, player, ModAdvancements.CHEAT_PENALTY), "no cheat penalty yet");
		for (String cheat : new String[] {"diamond_detector", "esp", "enchant_hack"}) {
			AugmentService.giveAugment(player, Mayhem.id(cheat), 1);
		}
		check(helper, done(server, player, ModAdvancements.CHEAT_PENALTY), "cheat penalty advancement");
		AugmentService.clear(player);
		check(helper, !done(server, player, ModAdvancements.SYNERGY_MASTER), "no finished synergy yet");
		giveTag(server, player, "cryomancer", 4);
		check(helper, !done(server, player, ModAdvancements.SYNERGY_MASTER), "a 4-stage synergy does not count");
		AugmentService.clear(player);
		giveTag(server, player, "guardian", 6);
		check(helper, !done(server, player, ModAdvancements.SYNERGY_MASTER), "guardian's 6th stage is battle royale only");
		AugmentService.clear(player);
		giveTag(server, player, "weak_point", 5);
		check(helper, !done(server, player, ModAdvancements.SYNERGY_MASTER), "5 of 6 is not the last stage");
		giveTag(server, player, "weak_point", 6);
		check(helper, done(server, player, ModAdvancements.SYNERGY_MASTER), "last stage advancement");
		AugmentService.clear(player);
		check(helper, !done(server, player, ModAdvancements.SYNERGY_BURST), "not 5 synergies yet");
		for (String tag : new String[] {"tamer", "thunder", "archer", "fisher", "miner"}) {
			giveTag(server, player, tag, 2);
		}
		check(helper, done(server, player, ModAdvancements.SYNERGY_BURST), "5 synergies advancement");
		finish(helper, player);
	}

	@GameTest
	public void polymorphAdvancementAwarded(GameTestHelper helper) {
		ServerPlayer player = start(helper, NO_ADVANCEMENT);
		MinecraftServer server = helper.getLevel().getServer();
		AugmentService.polymorph(player, com.mayhem.augment.AugmentTier.DIAMOND);
		check(helper, !done(server, player, ModAdvancements.POLYMORPH), "nothing to replace");
		AugmentService.giveAugment(player, Mayhem.id("sturdy_heart"), 1);
		AugmentService.polymorph(player, com.mayhem.augment.AugmentTier.DIAMOND);
		check(helper, done(server, player, ModAdvancements.POLYMORPH), "polymorph advancement");
		finish(helper, player);
	}

	/** 획득 시 1회 효과가 없는 그 태그 증강을 n개까지 준다(태그 증강이 모자라면 있는 만큼). */
	private static void giveTag(MinecraftServer server, ServerPlayer player, String tag, int n) {
		com.mayhem.augment.AugmentRegistry.lookup(server).listElements()
				.filter(h -> h.key().identifier().getNamespace().equals(Mayhem.MOD_ID) && h.value().tags().contains(tag))
				.filter(h -> h.value().effects().stream().noneMatch(e -> e instanceof com.mayhem.augment.effect.SynergyBonusEffect))
				.limit(n).forEach(h -> AugmentService.giveAugment(player, h.key().identifier(), 1));
	}

	// ---------- 도우미 ----------

	private static ServerPlayer start(GameTestHelper helper, XpRules rules) {
		GameState state = GameState.get(helper.getLevel().getServer());
		state.setXpRules(rules);
		if (!state.isConfigurable()) {
			state.reset();
		}
		state.start();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		return player;
	}

	private static void finish(GameTestHelper helper, ServerPlayer player) {
		AugmentService.clear(player);
		helper.succeed();
	}

	/** 그 자리에 블록을 놓고(설치 기록 없음) 캐서 얻은 경험치. */
	private static int mine(GameTestHelper helper, ServerPlayer player, Block block) {
		BlockPos pos = new BlockPos(0, 1, 0);
		helper.setBlock(pos, block);
		int before = AugmentService.data(player).xp();
		player.gameMode.destroyBlock(helper.absolutePos(pos));
		return AugmentService.data(player).xp() - before;
	}

	private static <T extends Mob> int kill(GameTestHelper helper, ServerPlayer player, EntityType<T> type,
			EntitySpawnReason reason) {
		T mob = helper.spawn(type, new BlockPos(2, 2, 2));
		if (reason != null) {
			MobXp.onSpawn(mob, reason);
		}
		int before = AugmentService.data(player).xp();
		((LivingEntity) mob).hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 10_000F);
		return AugmentService.data(player).xp() - before;
	}

	private static void awardAll(MinecraftServer server, ServerPlayer player, Identifier id) {
		AdvancementHolder holder = server.getAdvancements().get(id);
		if (holder == null) {
			throw new IllegalStateException("missing advancement " + id);
		}
		for (String criterion : holder.value().criteria().keySet()) {
			player.getAdvancements().award(holder, criterion);
		}
	}

	private static boolean done(MinecraftServer server, ServerPlayer player, Identifier id) {
		AdvancementHolder holder = server.getAdvancements().get(id);
		return holder != null && player.getAdvancements().getOrStartProgress(holder).isDone();
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
