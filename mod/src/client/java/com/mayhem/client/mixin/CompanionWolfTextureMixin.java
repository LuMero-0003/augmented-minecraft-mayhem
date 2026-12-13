package com.mayhem.client.mixin;

import com.mayhem.client.pet.CompanionTextures;
import net.minecraft.client.renderer.entity.WolfRenderer;
import net.minecraft.client.renderer.entity.state.WolfRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 울프라이더 늑대·늑구 고유 텍스처({@link CompanionTextures}) */
@Mixin(WolfRenderer.class)
public abstract class CompanionWolfTextureMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/animal/wolf/Wolf;Lnet/minecraft/client/renderer/entity/state/WolfRenderState;F)V",
			at = @At("RETURN"))
	private void mayhem$companionTexture(Wolf wolf, WolfRenderState state, float partialTick, CallbackInfo ci) {
		Identifier texture = CompanionTextures.wolf(wolf, state.isAngry);
		if (texture != null) {
			state.texture = texture;
		}
	}
}
