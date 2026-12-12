package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mayhem.mobility.LavaSwim;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 용암 수영: 용암 속 채굴도 물속 채굴로 판정한다(바다의 축복의 수중 채굴 속도가 용암에서도 적용). 서버·클라이언트 공용. */
@Mixin(Player.class)
public abstract class PlayerLavaMiningMixin {
	@ModifyExpressionValue(method = "getDestroySpeed", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Player;isEyeInFluid(Lnet/minecraft/tags/TagKey;)Z"))
	private boolean mayhem$lavaIsWater(boolean inWater) {
		Player self = (Player) (Object) this;
		return inWater || LavaSwim.has(self) && self.isEyeInFluid(FluidTags.LAVA);
	}
}
