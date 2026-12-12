package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mayhem.augment.ModAttributes;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 경험 증폭 {@code mayhem:xp_bonus}: 경험치 구슬로 얻는 바닐라 경험치 × (1 + 값). 소수점은 확률로 올린다. */
@Mixin(ExperienceOrb.class)
public abstract class ExperienceOrbBonusMixin {
	@WrapOperation(method = "playerTouch", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Player;giveExperiencePoints(I)V"))
	private void mayhem$bonus(Player player, int amount, Operation<Void> original) {
		double bonus = ModAttributes.value(player, ModAttributes.XP_BONUS);
		if (bonus > 0 && amount > 0) {
			double scaled = amount * (1 + bonus);
			int whole = (int) Math.floor(scaled);
			amount = whole + (player.getRandom().nextDouble() < scaled - whole ? 1 : 0);
		}
		original.call(player, amount);
	}
}
