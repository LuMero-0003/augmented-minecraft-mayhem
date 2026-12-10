package com.mayhem.client.mixin;

import com.mayhem.client.fx.VisualCueManager;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** GameRenderer가 매 프레임 읽는 후처리 목록에 모드 연출을 덧붙인다(서버 목록 뒤에 추가). */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerPostEffectsMixin {
	@Inject(method = "getActivePostEffects", at = @At("RETURN"), cancellable = true)
	private void mayhem$appendVisualCues(CallbackInfoReturnable<List<Identifier>> cir) {
		List<Identifier> cues = VisualCueManager.activeEffects();
		if (cues.isEmpty()) {
			return;
		}
		List<Identifier> combined = new ArrayList<>(cir.getReturnValue());
		combined.addAll(cues);
		cir.setReturnValue(combined);
	}
}
