package com.mayhem.client.mixin;

import com.mayhem.client.ScoutClient;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 정찰병: 배틀로얄에서 표시한 적 플레이어의 발광 테두리를 붉게. */
@Mixin(Entity.class)
public abstract class EntityTeamColorMixin {
	@Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
	private void mayhem$scoutRed(CallbackInfoReturnable<Integer> cir) {
		if (ScoutClient.red((Entity) (Object) this)) {
			cir.setReturnValue(ScoutClient.RED);
		}
	}
}
