package com.mayhem.client.mixin;

import com.mayhem.client.StatusWindowClient;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 상태창을 tick이 아니라 프레임마다 그린다(움직이는 대상에서 끊겨 보이지 않게). */
@Mixin(LevelExtractor.class)
public abstract class LevelExtractorStatusWindowMixin {
	@Inject(method = "extractGizmos", at = @At("HEAD"))
	private void mayhem$statusWindows(CallbackInfo ci) {
		try (var collection = ((LevelExtractor) (Object) this).collectPerFrameMainThreadGizmos()) {
			StatusWindowClient.render();
		}
	}
}
