package com.mayhem.client.mixin;

import com.mayhem.client.pet.CompanionTextures;
import net.minecraft.client.renderer.entity.state.PolarBearRenderState;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** 흉포한 북극곰 텍스처를 렌더 상태에 담는 칸 */
@Mixin(PolarBearRenderState.class)
public abstract class CompanionPolarBearStateMixin implements CompanionTextures.State {
	@Unique
	private @Nullable Identifier mayhem$texture;

	@Override
	public @Nullable Identifier mayhem$companionTexture() {
		return mayhem$texture;
	}

	@Override
	public void mayhem$setCompanionTexture(@Nullable Identifier texture) {
		mayhem$texture = texture;
	}
}
