package com.mayhem.test;

import com.mayhem.augment.AugmentService;
import com.mayhem.game.GameState;
import com.mayhem.item.ExplorerCompassItem;
import com.mayhem.item.ModItems;
import com.mayhem.loot.LootSense;
import com.mayhem.mobility.AirJump;
import com.mayhem.stealth.SilentSneak;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SculkSensorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.SculkSensorPhase;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.Vec3;

/** 효과 엔진 2차(2묶음): 공중 점프, 잠입(진동 차단), 상자 경험치, 미개봉 상자 감지, 아이템 1회 지급, 탐험가의 나침반. */
public class ExplorationGameTests {
	private static final Identifier EXPLORER = Identifier.fromNamespaceAndPath("mayhem_test", "t_explorer");

	@GameTest
	public void airJumpLimitAndFallReset(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.clear(player);
		Vec3 air = helper.absoluteVec(new Vec3(1.5, 5, 1.5));
		player.teleportTo(air.x, air.y, air.z);
		player.setOnGround(false);
		player.getAbilities().flying = false;
		check(helper, !AirJump.handle(player), "no air jump without augment");
		AugmentService.giveAugment(player, EXPLORER, 1);
		check(helper, AirJump.allowed(player) == 1 && AirJump.ATTRIBUTE.value().isClientSyncable(),
				"one air jump, synced to client");
		player.fallDistance = 6;
		check(helper, AirJump.handle(player) && player.fallDistance == 0, "air jump resets fall distance");
		check(helper, !AirJump.handle(player), "only one air jump before landing");
		player.setOnGround(true);
		check(helper, !AirJump.handle(player), "no air jump on the ground");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void silentSneakBlocksVibrations(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.clear(player);
		check(helper, !SilentSneak.suppresses(player, GameEvent.CONTAINER_OPEN), "no stealth without augment");
		AugmentService.giveAugment(player, EXPLORER, 1);
		player.setShiftKeyDown(false);
		check(helper, !SilentSneak.suppresses(player, GameEvent.BLOCK_PLACE), "standing: block place still heard");
		check(helper, SilentSneak.suppresses(player, GameEvent.CONTAINER_OPEN)
				&& SilentSneak.suppresses(player, GameEvent.CONTAINER_CLOSE), "containers always silent");

		// 실제 스컬크 감지기: 웅크린 채 낸 진동은 무시, 서서 낸 진동은 감지
		BlockPos sensor = new BlockPos(1, 1, 1);
		helper.setBlock(sensor, Blocks.SCULK_SENSOR);
		Vec3 source = helper.absoluteVec(new Vec3(4.5, 1.5, 1.5));
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					player.setShiftKeyDown(true);
					helper.getLevel().gameEvent(player, GameEvent.BLOCK_PLACE, source);
				})
				.thenIdle(15)
				.thenExecute(() -> {
					check(helper, SculkSensorBlock.getPhase(helper.getBlockState(sensor)) == SculkSensorPhase.INACTIVE,
							"sneaking vibration ignored");
					player.setShiftKeyDown(false);
					helper.getLevel().gameEvent(player, GameEvent.BLOCK_PLACE, source);
				})
				.thenWaitUntil(() -> {
					if (SculkSensorBlock.getPhase(helper.getBlockState(sensor)) != SculkSensorPhase.ACTIVE) {
						helper.fail("standing vibration should activate the sensor");
					}
				})
				.thenExecute(() -> AugmentService.clear(player))
				.thenSucceed();
	}

	@GameTest
	public void lootChestXpAndSense(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer plain = helper.makeMockServerPlayerInLevel();
		ServerPlayer explorer = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(plain);
		AugmentService.resetIfNewGame(explorer);
		AugmentService.giveAugment(explorer, EXPLORER, 1);
		BlockPos a = new BlockPos(1, 1, 1);
		BlockPos b = new BlockPos(3, 1, 1);
		BlockPos empty = new BlockPos(5, 1, 1);
		ChestBlockEntity chestA = lootChest(helper, a, true);
		ChestBlockEntity chestB = lootChest(helper, b, true);
		lootChest(helper, empty, false);

		check(helper, LootSense.radius(explorer) == 16 && LootSense.radius(plain) == 0, "loot sense radius");
		BlockPos center = helper.absolutePos(new BlockPos(3, 1, 1));
		List<BlockPos> sensed = LootSense.scan(helper.getLevel(), center, 6);
		check(helper, sensed.contains(helper.absolutePos(a)) && sensed.contains(helper.absolutePos(b))
				&& !sensed.contains(helper.absolutePos(empty)), "unopened loot chests sensed: " + sensed);

		int xp = AugmentService.data(plain).xp();
		chestA.unpackLootTable(plain);
		int base = GameState.get(server).xpRules().chestOpened();
		check(helper, AugmentService.data(plain).xp() == xp + base, "chest xp " + base);
		chestA.unpackLootTable(plain);
		check(helper, AugmentService.data(plain).xp() == xp + base, "no xp for an opened chest");
		check(helper, !LootSense.scan(helper.getLevel(), center, 6).contains(helper.absolutePos(a)), "opened chest no longer sensed");

		int explorerXp = AugmentService.data(explorer).xp();
		chestB.unpackLootTable(explorer);
		check(helper, AugmentService.data(explorer).xp() == explorerXp + Math.round(base * 1.5),
				"chest xp bonus +50%: " + (AugmentService.data(explorer).xp() - explorerXp));
		AugmentService.clear(plain);
		AugmentService.clear(explorer);
		helper.succeed();
	}

	@GameTest
	public void grantItemOncePerGame(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		state.reset();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.clear(player);
		AugmentService.giveAugment(player, EXPLORER, 1);
		check(helper, compasses(player) == 0, "no grant in the lobby");
		running(server);
		AugmentService.applyEffects(player);
		check(helper, compasses(player) == 1, "compass granted when running");
		AugmentService.applyEffects(player);
		check(helper, compasses(player) == 1, "granted only once per game");
		running(server);
		AugmentService.applyEffects(player);
		check(helper, compasses(player) == 2, "granted again in a new game");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void explorerCompassTargets(GameTestHelper helper) {
		var structures = helper.getLevel().registryAccess().lookupOrThrow(Registries.STRUCTURE);
		for (int i = 0; i < ExplorerCompassItem.TARGETS.size(); i++) {
			var tag = structures.get(ExplorerCompassItem.tag(i));
			check(helper, tag.isPresent() && tag.get().size() > 0, "structure tag has entries: " + ExplorerCompassItem.TARGETS.get(i));
		}
		check(helper, ExplorerCompassItem.TARGETS.stream().noneMatch(t -> t.contains("end") || t.contains("stronghold")),
				"end city / stronghold excluded");
		ItemStack compass = new ItemStack(ModItems.EXPLORER_COMPASS);
		check(helper, ExplorerCompassItem.target(compass) == 0, "default target");
		ExplorerCompassItem.select(compass, 3);
		check(helper, ExplorerCompassItem.target(compass) == 3
				&& compass.get(net.minecraft.core.component.DataComponents.LORE) != null, "target selected with lore");
		helper.succeed();
	}

	private static ChestBlockEntity lootChest(GameTestHelper helper, BlockPos pos, boolean loot) {
		helper.setBlock(pos, Blocks.CHEST);
		ChestBlockEntity chest = (ChestBlockEntity) helper.getBlockEntity(pos, ChestBlockEntity.class);
		if (loot) {
			chest.setLootTable(BuiltInLootTables.SIMPLE_DUNGEON, 1L);
		}
		return chest;
	}

	private static int compasses(ServerPlayer player) {
		int count = 0;
		for (ItemStack stack : player.getInventory()) {
			if (stack.is(ModItems.EXPLORER_COMPASS)) {
				count += stack.getCount();
			}
		}
		return count;
	}

	private static void running(MinecraftServer server) {
		GameState state = GameState.get(server);
		state.reset();
		if (state.battleRoyale()) {
			state.setBattleRoyale(false);
		}
		state.start();
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
