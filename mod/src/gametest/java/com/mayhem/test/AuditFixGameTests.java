package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.ModAttributes;
import com.mayhem.build.Builder;
import com.mayhem.combat.AugmentDamage;
import com.mayhem.combat.DamageHooks;
import com.mayhem.combat.Phoenix;
import com.mayhem.combat.PhoenixEgg;
import com.mayhem.combat.Pyromancer;
import com.mayhem.combat.ThrownAxe;
import com.mayhem.game.BattleRoyale;
import com.mayhem.game.BattleRoyaleRun;
import com.mayhem.game.BattleRoyaleSettings;
import com.mayhem.game.BattleRoyaleTestAccess;
import com.mayhem.game.GameState;
import com.mayhem.item.BoundItems;
import com.mayhem.item.ModItems;
import com.mayhem.network.ActiveStatePayload;
import com.mayhem.skill.DefenseSkills;
import com.mayhem.skill.Skill;
import com.mayhem.skill.SkillService;
import com.mayhem.wild.Sailor;
import io.netty.buffer.Unpooled;
import java.util.Collections;
import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;

/** 2026-12-16 점검에서 찾은 버그: 4번째 액티브 칸 패킷, 불길 연쇄, 휴대용 모루, 불사조 포탈, 아이템 소실·복제, 황금 사과, 포션 합성. */
public class AuditFixGameTests {
	@GameTest
	public void fourActiveSlotsFitThePacket(GameTestHelper helper) {
		var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		var slots = Collections.nCopies(SkillService.MAX_ACTIVE_SLOTS, ActiveStatePayload.Slot.EMPTY);
		ActiveStatePayload.CODEC.encode(buf, new ActiveStatePayload(slots, List.of(), false));
		check(helper, ActiveStatePayload.CODEC.decode(buf).slots().size() == 4, "four slots");
		helper.succeed();
	}

	/** 불길 피해로 죽은 순간 새 불길이 생겨도(화염술사 5) 서버가 멈추지 않는다 */
	@GameTest(maxTicks = 60)
	public void fireZoneKillAddsAnotherZone(GameTestHelper helper) {
		ServerPlayer owner = player(helper);
		ServerPlayer victim = player(helper);
		Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 2, 5));
		zombie.setHealth(1);
		victim.snapTo(zombie.position());
		Skill.Context context = new Skill.Context(owner, 1, victim, 0);
		int[] chained = {0};
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity == zombie && Pyromancer.fireZone(context)) {
				chained[0]++;
			}
		});
		check(helper, Pyromancer.fireZone(context), "zone");
		helper.runAfterDelay(20, () -> {
			check(helper, !zombie.isAlive() && chained[0] == 1, "killed inside the zone");
			helper.succeed();
		});
	}

	@GameTest
	public void portableAnvilReturnsItems(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		ModItems.PORTABLE_ANVIL.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
		player.containerMenu.getSlot(0).set(new ItemStack(Items.DIAMOND_SWORD));
		player.containerMenu.getSlot(1).set(new ItemStack(Items.DIAMOND, 3));
		player.closeContainer();
		check(helper, count(player, Items.DIAMOND_SWORD) == 1 && count(player, Items.DIAMOND) == 3, "inputs came back");
		helper.succeed();
	}

	@GameTest(maxTicks = 40)
	public void phoenixSurvivesLostEgg(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		player.getAttribute(ModAttributes.PHOENIX).setBaseValue(1);
		check(helper, !ServerLivingEntityEvents.ALLOW_DEATH.invoker().allowDeath(player, player.damageSources().generic(), 100), "egg");
		PhoenixEgg egg = helper.getLevel().getEntitiesOfClass(PhoenixEgg.class, player.getBoundingBox().inflate(1)).getFirst();
		check(helper, !egg.canUsePortal(true), "the egg stays in its dimension");
		egg.remove(Entity.RemovalReason.CHANGED_DIMENSION);
		helper.runAfterDelay(5, () -> {
			check(helper, !Phoenix.shielded(player), "no endless protection");
			check(helper, player.gameMode.getGameModeForPlayer() != GameType.SPECTATOR && player.getHealth() > 1, "revived");
			player.getAttribute(ModAttributes.PHOENIX).setBaseValue(0);
			helper.succeed();
		});
	}

	@GameTest
	public void sailorTridentWaitsForRespawn(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer player = player(helper);
		GameState state = begin(server, List.of(player, player(helper), player(helper)));
		try {
			GameType mode = player.gameMode();
			player.setGameMode(GameType.SPECTATOR);
			drop(helper, player);
			check(helper, count(player, Items.TRIDENT) == 1, "a waiting player keeps the trident");
			player.getInventory().clearContent();
			state.setBattleRoyaleRun(state.battleRoyaleRun().withLives(player.getStringUUID(), 0));
			ItemEntity gone = drop(helper, player);
			check(helper, count(player, Items.TRIDENT) == 0 && gone.isRemoved(), "an eliminated player loses it");
			player.setGameMode(mode);
		} finally {
			finish(server);
		}
		helper.succeed();
	}

	@GameTest(maxTicks = 320)
	public void blockedAxesAreNotLost(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		AugmentService.giveAugment(player, Mayhem.id("guardian_orbs"), 1);
		AugmentService.giveAugment(player, Mayhem.id("guardian_dome"), 1);
		Zombie thrower = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 2, 7));
		helper.runAfterDelay(260, () -> {
			ThrownAxe axe = axe(helper, thrower, player.getEyePosition(), Vec3.ZERO);
			check(helper, DamageHooks.immune(player, player.damageSources().thrown(axe, thrower)), "an orb blocks it");
			check(helper, !axe.isRemoved(), "the axe is still there to fall down");
			check(helper, SkillService.useActive(player, 0) == SkillService.Result.OK, "dome");
			ThrownAxe flying = axe(helper, thrower, player.position().add(0, 1, 5.5), new Vec3(0, 0, -1.5));
			helper.getLevel().addFreshEntity(flying);
			helper.runAfterDelay(10, () -> {
				check(helper, flying.isRemoved(), "stopped by the dome");
				List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(12),
						e -> e.getItem().is(Items.DIAMOND_AXE));
				check(helper, drops.size() == 1, "dropped as an item " + drops.size());
				drops.forEach(Entity::discard);
				helper.succeed();
			});
		});
	}

	@GameTest
	public void bladeWardDoesNotStealItems(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		AugmentService.giveAugment(player, Mayhem.id("blade_ward"), 1);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.OK, "ward");
		Zombie enemy = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 2, 7));
		Vec3 front = player.getEyePosition().add(0, 0, 2);
		ThrownEnderpearl pearl = new ThrownEnderpearl(helper.getLevel(), enemy, new ItemStack(Items.ENDER_PEARL));
		pearl.setPos(front);
		pearl.setDeltaMovement(0, 0, -1);
		check(helper, !DefenseSkills.wards(player, pearl), "pearls pass");
		ThrownAxe axe = axe(helper, enemy, front, new Vec3(0, 0, -1));
		player.deflection(axe).deflect(axe, player, player.getRandom(), Vec3.ZERO);
		check(helper, axe.getDeltaMovement().z > 0, "axe is knocked back");
		helper.runAfterDelay(2, () -> {
			check(helper, axe.getOwner() == enemy, "the axe keeps its owner");
			helper.succeed();
		});
	}

	@GameTest
	public void blockSaveSkipsValuables(GameTestHelper helper) {
		for (var item : List.of(Items.COBBLESTONE, Items.OAK_PLANKS, Items.DIRT, Items.GLASS)) {
			check(helper, Builder.saveable(new ItemStack(item)), "building blocks are saved: " + item);
		}
		for (var item : List.of(Items.DIAMOND_BLOCK, Items.NETHERITE_BLOCK, Items.GOLD_BLOCK, Items.HAY_BLOCK, Items.ANCIENT_DEBRIS,
				Items.DIAMOND_ORE, Items.SHULKER_BOX, Items.CHEST, Items.BEACON)) {
			check(helper, !Builder.saveable(new ItemStack(item)), "never duplicated: " + item);
		}
		helper.succeed();
	}

	/** 탈락 처리(인벤토리는 상자로) 뒤 서버를 다시 켜도 재접속 때 인벤토리를 비운다 */
	@GameTest
	public void forfeitSurvivesRestart(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer player = player(helper);
		GameState state = begin(server, List.of(player, player(helper), player(helper)));
		try {
			player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 5));
			BattleRoyaleTestAccess.forfeit(player, helper.absolutePos(new BlockPos(1, 4, 1)));
			var saved = BattleRoyaleRun.CODEC.encodeStart(NbtOps.INSTANCE, state.battleRoyaleRun()).getOrThrow();
			BattleRoyaleTestAccess.clearMemory();
			state.setBattleRoyaleRun(BattleRoyaleRun.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow());
			BattleRoyaleTestAccess.join(player);
			check(helper, count(player, Items.DIAMOND) == 0, "no second copy");
			player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 5));
			BattleRoyaleTestAccess.join(player);
			check(helper, count(player, Items.DIAMOND) == 5, "cleared only once");
		} finally {
			finish(server);
		}
		helper.succeed();
	}

	@GameTest
	public void forfeitChestKeepsOtherContainers(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(3, 3, 3));
		level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
		((BarrelBlockEntity) level.getBlockEntity(pos)).setItem(0, new ItemStack(Items.EMERALD));
		BattleRoyaleTestAccess.dropChest(level, pos, Collections.nCopies(40, new ItemStack(Items.DIAMOND_PICKAXE)));
		check(helper, level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel && barrel.getItem(0).is(Items.EMERALD),
				"the barrel is untouched");
		int found = 0;
		for (BlockPos at : BlockPos.betweenClosed(pos.offset(-4, -4, -4), pos.offset(4, 4, 4))) {
			if (level.getBlockEntity(at) instanceof ChestBlockEntity chest) {
				found += chest.countItem(Items.DIAMOND_PICKAXE);
				chest.clearContent();
				level.setBlockAndUpdate(at.immutable(), Blocks.AIR.defaultBlockState());
			}
		}
		check(helper, found == 40, "everything is in chests " + found);
		helper.succeed();
	}

	@GameTest
	public void boundItemOnCursorIsKept(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		ItemStack bound = new ItemStack(Items.DIAMOND_PICKAXE);
		bound.set(ModItems.BOUND, net.minecraft.util.Unit.INSTANCE);
		player.containerMenu.setCarried(bound);
		ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(player.connection, helper.getLevel().getServer());
		check(helper, player.containerMenu.getCarried().isEmpty(), "taken off the cursor");
		BoundItems.restore(player);
		check(helper, count(player, Items.DIAMOND_PICKAXE) == 1, "given back on join");
		helper.succeed();
	}

	/** 황금 사과 2배는 사과 자체 효과에만 걸리고, 이어 먹어도 커지지 않는다 */
	@GameTest(maxTicks = 40)
	public void goldenAppleBoostDoesNotStack(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		player.getAttribute(ModAttributes.GOLDEN_APPLE_BOOST).setBaseValue(1);
		eat(helper, player);
		helper.runAfterDelay(3, () -> {
			appleEffects(helper, player);
			eat(helper, player);
		});
		helper.runAfterDelay(6, () -> {
			appleEffects(helper, player);
			player.getAttribute(ModAttributes.GOLDEN_APPLE_BOOST).setBaseValue(0);
			helper.succeed();
		});
	}

	@GameTest
	public void imbuedWeaponNeedsMeleeHit(GameTestHelper helper) {
		ServerPlayer player = player(helper);
		ItemStack sword = new ItemStack(Items.IRON_SWORD);
		sword.set(ModItems.IMBUED_POTION, new PotionContents(Potions.WEAKNESS));
		player.setItemInHand(InteractionHand.MAIN_HAND, sword);
		var skill = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(3, 2, 5));
		AugmentDamage.deal(player, skill, player.damageSources().playerAttack(player), 2, false);
		check(helper, skill.getHealth() < skill.getMaxHealth() && !skill.hasEffect(MobEffects.WEAKNESS), "not on skill damage");
		AugmentDamage.deal(player, skill, player.damageSources().playerAttack(player), 2, true);
		check(helper, skill.hasEffect(MobEffects.WEAKNESS), "augment hits that count as normal attacks");
		var melee = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(5, 2, 5));
		melee.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 2);
		check(helper, melee.hasEffect(MobEffects.WEAKNESS), "on melee hits");
		helper.succeed();
	}

	private static void eat(GameTestHelper helper, ServerPlayer player) {
		new ItemStack(Items.GOLDEN_APPLE).finishUsingItem(helper.getLevel(), player);
	}

	private static void appleEffects(GameTestHelper helper, ServerPlayer player) {
		MobEffectInstance regeneration = player.getEffect(MobEffects.REGENERATION);
		MobEffectInstance absorption = player.getEffect(MobEffects.ABSORPTION);
		check(helper, regeneration != null && regeneration.getAmplifier() == 3 && regeneration.getDuration() <= 200
				&& regeneration.getDuration() > 150, "regeneration IV for 10 seconds " + regeneration);
		check(helper, absorption != null && absorption.getAmplifier() == 1 && absorption.getDuration() <= 4800,
				"absorption II for 4 minutes " + absorption);
	}

	private static ItemEntity drop(GameTestHelper helper, ServerPlayer owner) {
		ItemStack trident = new ItemStack(Items.TRIDENT);
		CompoundTag tag = new CompoundTag();
		tag.putBoolean(Sailor.MARK, true);
		tag.putString(Sailor.OWNER, owner.getStringUUID());
		trident.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		Vec3 at = helper.absoluteVec(new Vec3(3, 3, 3));
		ItemEntity item = new ItemEntity(helper.getLevel(), at.x, at.y, at.z, trident);
		helper.getLevel().addFreshEntity(item);
		return item;
	}

	private static ThrownAxe axe(GameTestHelper helper, Zombie owner, Vec3 at, Vec3 motion) {
		ThrownAxe axe = new ThrownAxe(helper.getLevel(), owner, new ItemStack(Items.DIAMOND_AXE), 5);
		axe.setPos(at);
		axe.setDeltaMovement(motion);
		return axe;
	}

	private static int count(ServerPlayer player, net.minecraft.world.item.Item item) {
		int count = 0;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			count += stack.is(item) ? stack.getCount() : 0;
		}
		return count;
	}

	private static ServerPlayer player(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.getAbilities().invulnerable = false;
		player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
		Vec3 at = helper.absoluteVec(new Vec3(3.5, 2, 2.5));
		player.snapTo(at.x, at.y, at.z, 0, 0);
		player.setYHeadRot(0);
		return player;
	}

	private static GameState begin(MinecraftServer server, List<ServerPlayer> players) {
		GameState state = GameState.get(server);
		state.reset();
		state.setBattleRoyale(true);
		state.setBattleRoyaleSettings(new BattleRoyaleSettings(2, 10_000, 9_000, 2, 600, 60, 0, 0.5F, 40, 10, 5, true));
		state.start();
		BattleRoyaleTestAccess.start(server, players);
		return state;
	}

	private static void finish(MinecraftServer server) {
		GameState state = GameState.get(server);
		state.reset();
		BattleRoyale.onReset(server);
		state.setBattleRoyale(false);
		state.setBattleRoyaleSettings(BattleRoyaleSettings.DEFAULT);
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}