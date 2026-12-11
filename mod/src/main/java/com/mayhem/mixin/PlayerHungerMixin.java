package com.mayhem.mixin;

import com.mayhem.farm.Appetite;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** 소식가·대식가: 허기 소모량 배율({@code mayhem:hunger_rate}). */
@Mixin(Player.class)
public abstract class PlayerHungerMixin {
	@ModifyVariable(method = "causeFoodExhaustion", at = @At("HEAD"), argsOnly = true)
	private float mayhem$hungerRate(float exhaustion) {
		return Appetite.scale((Player) (Object) this, exhaustion);
	}
}
