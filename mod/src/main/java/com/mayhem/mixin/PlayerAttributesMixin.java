package com.mayhem.mixin;

import com.mayhem.loot.ChestLootBonus;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 플레이어 기본 속성에 모드 속성(mayhem:chest_loot_bonus)을 추가한다. */
@Mixin(Player.class)
public abstract class PlayerAttributesMixin {
	@Inject(method = "createAttributes", at = @At("RETURN"))
	private static void mayhem$addAttributes(CallbackInfoReturnable<AttributeSupplier.Builder> cir) {
		cir.getReturnValue().add(ChestLootBonus.ATTRIBUTE).add(com.mayhem.mining.MiningBonus.FORTUNE)
				.add(com.mayhem.mining.MiningBonus.AUTO_SMELT).add(com.mayhem.mobility.AirJump.ATTRIBUTE)
				.add(com.mayhem.stealth.SilentSneak.ATTRIBUTE).add(com.mayhem.loot.LootSense.ATTRIBUTE)
				.add(com.mayhem.augment.AugmentXpSources.CHEST_XP_BONUS)
				.add(com.mayhem.mining.OreSense.ATTRIBUTE).add(com.mayhem.mining.InstantMine.ATTRIBUTE)
				.add(com.mayhem.mobility.LavaSwim.ATTRIBUTE)
				.add(com.mayhem.shop.ShopService.DISCOUNT).add(com.mayhem.monster.MonsterAugments.THREAT_BONUS)
				.add(com.mayhem.augment.AugmentService.HIDDEN_CARDS)
				.add(com.mayhem.mining.VeinMine.ATTRIBUTE).add(com.mayhem.skill.KillAura.ATTRIBUTE)
				.add(com.mayhem.skill.KillAura.PLAYERS).add(com.mayhem.stealth.Esp.ATTRIBUTE).add(com.mayhem.stealth.Esp.PLAYERS)
				.add(com.mayhem.enchant.Enchanting.DISCOUNT).add(com.mayhem.enchant.Enchanting.ANVIL_DISCOUNT)
				.add(com.mayhem.enchant.Enchanting.OPTIMAL).add(com.mayhem.enchant.Enchanting.REVEAL)
				.add(com.mayhem.pet.Companions.Kind.WOLF.attribute).add(com.mayhem.pet.Companions.Kind.POLAR_BEAR.attribute)
				.add(com.mayhem.pet.TamerBonus.HEALTH).add(com.mayhem.pet.TamerBonus.DAMAGE).add(com.mayhem.cheat.BanWave.ATTRIBUTE)
				.add(com.mayhem.enchant.Enchanting.XP_PAYBACK).add(com.mayhem.gear.LowTierBoost.ATTRIBUTE)
				.add(com.mayhem.farm.CropGrowth.ATTRIBUTE).add(com.mayhem.farm.CropGrowth.FARM_RANGE)
				.add(com.mayhem.pet.Companions.Kind.SWIFT_WOLF.attribute)
				.add(com.mayhem.pet.Companions.Kind.SKELETON_KNIGHT.attribute).add(com.mayhem.pet.Companions.Kind.GOLEM_GUARD.attribute).add(com.mayhem.pet.TamerBonus.PEACE)
				.add(com.mayhem.farm.Appetite.HUNGER_RATE).add(com.mayhem.farm.FarmerSkills.TWERK)
				.add(com.mayhem.farm.FarmerSkills.HARVEST_XP)
				.add(com.mayhem.combat.Archery.DAMAGE).add(com.mayhem.combat.Archery.SPEED)
				.add(com.mayhem.combat.Archery.GRAVITY).add(com.mayhem.combat.Archery.DRAW_TIME)
				.add(com.mayhem.combat.Archery.VOLLEY).add(com.mayhem.combat.Archery.SPLIT)
				.add(com.mayhem.combat.Archery.BOUNCE).add(com.mayhem.combat.Archery.HOMING)
				.add(com.mayhem.combat.Archery.FREEZE).add(com.mayhem.combat.Archery.INFINITE)
				.add(com.mayhem.combat.Archery.CROSSBOW).add(com.mayhem.combat.Archery.MOUNTED)
				.add(com.mayhem.stealth.Assassin.DETECTION).add(com.mayhem.stealth.Assassin.SNEAK_DETECTION)
				.add(com.mayhem.stealth.Assassin.BACKSTAB).add(com.mayhem.stealth.Assassin.ARMOR_PIERCE)
				.add(com.mayhem.stealth.Assassin.SNEAK_VANISH)
				.add(com.mayhem.alchemy.Alchemy.DURATION).add(com.mayhem.alchemy.Alchemy.RADIUS)
				.add(com.mayhem.alchemy.Alchemy.SELF_IMMUNE).add(com.mayhem.alchemy.Alchemy.AMPLIFY)
				.add(com.mayhem.alchemy.Alchemy.SAVE).add(com.mayhem.alchemy.Alchemy.CAULDRON)
				.add(com.mayhem.alchemy.ImbuedGear.ATTRIBUTE)
				.add(com.mayhem.gear.Blacksmith.DURABILITY_SAVING).add(com.mayhem.gear.Blacksmith.ANVIL_PROTECT)
				.add(com.mayhem.gear.Blacksmith.REPAIR_DISCOUNT).add(com.mayhem.gear.Blacksmith.AUTO_REPAIR)
				.add(com.mayhem.gear.Blacksmith.STEEL).add(com.mayhem.stealth.Scout.ATTRIBUTE)
				.add(com.mayhem.shop.ShopService.SELL_HAY).add(com.mayhem.shop.ShopService.SELL_POTIONS);
		com.mayhem.augment.ModAttributes.addTo(cir.getReturnValue());
	}
}
