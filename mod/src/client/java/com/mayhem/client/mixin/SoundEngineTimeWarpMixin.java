package com.mayhem.client.mixin;

import com.mayhem.client.fx.TimeWarpClient;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 시간 감속 중 새로 나는 소리의 음높이를 낮춘다(바닐라 하한 0.5 아래로도, 최소 0.3). */
@Mixin(SoundEngine.class)
public class SoundEngineTimeWarpMixin {
	@Inject(method = "calculatePitch", at = @At("RETURN"), cancellable = true)
	private void mayhem$slowPitch(SoundInstance sound, CallbackInfoReturnable<Float> cir) {
		float scale = TimeWarpClient.pitchScale(sound);
		if (scale < 1F) {
			cir.setReturnValue(Math.max(0.3F, cir.getReturnValueF() * scale));
		}
	}
}
