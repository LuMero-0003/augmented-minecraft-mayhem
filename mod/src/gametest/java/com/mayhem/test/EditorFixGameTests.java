package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.combat.Crits;
import com.mayhem.game.BattleRoyaleSettings;
import com.mayhem.game.GameState;
import com.mayhem.item.ModItems;
import com.mayhem.item.PortableCraftingMenu;
import com.mayhem.monster.MonsterFaction;
import com.mayhem.monster.MonsterFactionApply;
import com.mayhem.monster.MonsterGroup;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 2026-12-14 편집기 메모 반영: 몬스터 그룹 분리, 무기별 치명타, 휴대용 작업대, 배틀로얄 평화 시간. */
public class EditorFixGameTests {
	@GameTest
	public void monsterAugmentStaysInGroup(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		state.reset();
		if (state.battleRoyale()) {
			state.setBattleRoyale(false);
		}
		state.start();
		MonsterFaction faction = MonsterFaction.get(server);
		faction.addOwned(Identifier.fromNamespaceAndPath(Mayhem.MOD_ID, "illager"), Mayhem.id("warlord"));
		Zombie zombie = EntityTypes.ZOMBIE.spawn(helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 1)), EntitySpawnReason.MOB_SUMMONED);
		Vindicator vindicator = EntityTypes.VINDICATOR.spawn(helper.getLevel(), helper.absolutePos(new BlockPos(3, 1, 1)),
				EntitySpawnReason.MOB_SUMMONED);
		MonsterFactionApply.sync(zombie);
		MonsterFactionApply.sync(vindicator);
		check(helper, !MonsterFactionApply.augments(zombie).contains(Mayhem.id("warlord")), "zombie lacks illager augment");
		check(helper, MonsterFactionApply.augments(vindicator).contains(Mayhem.id("warlord")), "vindicator has warlord");
		check(helper, zombie.getMaxHealth() == 20, "zombie health unchanged: " + zombie.getMaxHealth());
		check(helper, !MonsterFactionApply.sameGroup(zombie, vindicator), "different groups are not allies");
		check(helper, MonsterGroup.ALL != null, "all group");
		zombie.discard();
		vindicator.discard();
		helper.succeed();
	}

	@GameTest
	public void weaponCritBonus(GameTestHelper helper) {
		check(helper, Crits.weaponBonus(ItemStack.EMPTY) == 0, "bare hand");
		check(helper, Crits.weaponBonus(new ItemStack(Items.STICK)) == 0, "not a weapon");
		check(helper, Crits.weaponBonus(new ItemStack(Items.IRON_AXE)) == 0.05, "axe");
		check(helper, Crits.weaponBonus(new ItemStack(Items.MACE)) == 0.05, "mace");
		check(helper, Crits.weaponBonus(new ItemStack(Items.DIAMOND_SWORD)) == 0.10, "sword");
		check(helper, Crits.weaponBonus(new ItemStack(Items.BOW)) == 0.10, "bow");
		check(helper, Crits.weaponBonus(new ItemStack(Items.CROSSBOW)) == 0.10, "crossbow");
		check(helper, Crits.weaponBonus(new ItemStack(Items.TRIDENT)) == 0.15, "trident");
		check(helper, Crits.weaponBonus(new ItemStack(Items.IRON_SPEAR)) == 0.15, "spear");
		check(helper, Crits.weaponBonus(new ItemStack(ModItems.IRON_DAGGER)) == 0.20, "dagger");
		check(helper, Crits.weaponBonus(new ItemStack(ModItems.EXCALIBUR)) == 0.30, "excalibur crit chance");
		check(helper, Crits.weaponDamage(new ItemStack(ModItems.EXCALIBUR)) == 0.20, "excalibur crit damage");
		check(helper, Crits.weaponDamage(new ItemStack(Items.DIAMOND_SWORD)) == 0, "other swords have no crit damage bonus");
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		check(helper, Math.abs(player.getAttributeValue(com.mayhem.augment.ModAttributes.CRIT_CHANCE) - Crits.BASE_CHANCE) < 1e-6,
				"base crit 10%");
		helper.succeed();
	}

	@GameTest
	public void portableWorkbenchCrafts(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		PortableCraftingMenu menu = new PortableCraftingMenu(1, player.getInventory());
		menu.getInputGridSlots().getFirst().set(new ItemStack(Items.OAK_LOG));
		menu.slotsChanged(menu.getInputGridSlots().getFirst().container);
		check(helper, menu.getResultSlot().getItem().is(Items.OAK_PLANKS), "log crafts planks: " + menu.getResultSlot().getItem());
		menu.removed(player);
		check(helper, player.getInventory().countItem(Items.OAK_LOG) == 1, "closing returns the grid items");
		helper.succeed();
	}

	@GameTest
	public void borderWaitsForPeace(GameTestHelper helper) {
		BattleRoyaleSettings settings = BattleRoyaleSettings.DEFAULT;
		long first = Math.max(settings.peaceSeconds(), settings.waitSeconds()) * 20L;
		check(helper, settings.shrinkStartTicks(0) == first, "first shrink after peace");
		check(helper, settings.shrinkStartTicks(0) >= settings.peaceSeconds() * 20L, "no shrink during peace");
		check(helper, settings.shrinkStartTicks(1) == first + settings.cycleTicks(), "then every cycle");
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void camouflageIgnoresLooking(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.snapTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1, 1, 1)));
		helper.onEachTick(() -> player.setYRot(player.getYRot() + 3));
		helper.runAfterDelay(com.mayhem.game.BrPerks.CAMOUFLAGE_TICKS + 10, () -> {
			int idle = com.mayhem.game.BrPerksTestAccess.idleTicks(player);
			check(helper, idle >= com.mayhem.game.BrPerks.CAMOUFLAGE_TICKS, "still while looking around: " + idle);
			helper.succeed();
		});
	}
	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
