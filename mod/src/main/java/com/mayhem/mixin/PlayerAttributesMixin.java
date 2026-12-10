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
				.add(com.mayhem.mobility.LavaSwim.ATTRIBUTE);
	}
}
