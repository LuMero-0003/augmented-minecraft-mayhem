package com.mayhem.client.mixin;

import com.mayhem.client.pet.CompanionTextures;
import net.minecraft.client.renderer.entity.PolarBearRenderer;
import net.minecraft.client.renderer.entity.state.PolarBearRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.animal.polarbear.PolarBear;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 흉포한 북극곰 고유 텍스처({@link CompanionTextures}) */
@Mixin(PolarBearRenderer.class)
public abstract class CompanionPolarBearTextureMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/animal/polarbear/PolarBear;Lnet/minecraft/client/renderer/entity/state/PolarBearRenderState;F)V",
			at = @At("RETURN"))
	private void mayhem$companionTexture(PolarBear bear, PolarBearRenderState state, float partialTick, CallbackInfo ci) {
		((CompanionTextures.State) state).mayhem$setCompanionTexture(CompanionTextures.polarBear(bear));
	}

	@Inject(method = "getTextureLocation(Lnet/minecraft/client/renderer/entity/state/PolarBearRenderState;)Lnet/minecraft/resources/Identifier;",
			at = @At("HEAD"), cancellable = true)
	private void mayhem$useCompanionTexture(PolarBearRenderState state, CallbackInfoReturnable<Identifier> cir) {
		Identifier texture = ((CompanionTextures.State) state).mayhem$companionTexture();
		if (texture != null) {
			cir.setReturnValue(texture);
		}
	}
}
