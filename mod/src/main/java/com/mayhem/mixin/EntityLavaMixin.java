package com.mayhem.mixin;

import com.mayhem.mobility.LavaSwim;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 용암 수영(LavaSwim, 화산태생): 용암에 닿아도 불붙지 않고 용암 피해를 받지 않는다.
 * 용암을 물로 판정한다(2026-12-13 결정): 물에 있는지·물속인지가 용암에서도 참이라 물 증강
 * (돌고래 지느러미·바다의 축복 등)과 수영 자세가 용암에서도 그대로 동작한다. 서버·클라이언트 공용.
 * 숨(익사)은 눈이 실제 물에 있을 때만 줄어든다(isEyeInFluid는 바꾸지 않음).
 */
@Mixin(Entity.class)
public abstract class EntityLavaMixin {
	@Inject(method = {"lavaHurt", "lavaIgnite"}, at = @At("HEAD"), cancellable = true)
	private void mayhem$lavaImmune(CallbackInfo ci) {
		if (LavaSwim.has((Entity) (Object) this)) {
			ci.cancel();
		}
	}

	@Inject(method = "isInWater", at = @At("RETURN"), cancellable = true)
	private void mayhem$lavaIsWater(CallbackInfoReturnable<Boolean> cir) {
		Entity self = (Entity) (Object) this;
		if (!cir.getReturnValueZ() && LavaSwim.has(self) && self.isInLava()) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "isUnderWater", at = @At("RETURN"), cancellable = true)
	private void mayhem$underLava(CallbackInfoReturnable<Boolean> cir) {
		Entity self = (Entity) (Object) this;
		if (!cir.getReturnValueZ() && LavaSwim.has(self) && self.isEyeInFluid(FluidTags.LAVA)) {
			cir.setReturnValue(true);
		}
	}
}
