package com.mayhem.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mayhem.combat.WaterPrison;
import net.minecraft.client.gui.Hud;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 물 감옥: 물 밖에서도 산소 방울이 물속처럼 보이고 터진다. */
@Mixin(Hud.class)
public abstract class HudWaterPrisonMixin {
	@WrapOperation(method = "extractAirBubbles", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Player;isEyeInFluid(Lnet/minecraft/tags/TagKey;)Z"))
	private boolean mayhem$prisonAir(Player player, TagKey<Fluid> fluid, Operation<Boolean> original) {
		return original.call(player, fluid) || WaterPrison.active(player);
	}
}
