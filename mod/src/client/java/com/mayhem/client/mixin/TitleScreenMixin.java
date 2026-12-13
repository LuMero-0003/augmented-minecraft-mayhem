package com.mayhem.client.mixin;

import com.mayhem.client.ui.TitleArt;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.LogoRenderer;
import net.minecraft.client.gui.components.SplashRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 메인화면(시안 A): 파노라마 → 배경 그림, 바닐라 로고 → 카드·로고·부제, 스플래시 문구 숨김. TitleArt 참고. */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {
	protected TitleScreenMixin(Component title) {
		super(title);
	}

	@WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/TitleScreen;extractPanorama(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"))
	private void mayhem$background(TitleScreen self, GuiGraphicsExtractor graphics, Operation<Void> original) {
		TitleArt.background(graphics);
	}

	@WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/components/LogoRenderer;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IF)V"))
	private void mayhem$logo(LogoRenderer logo, GuiGraphicsExtractor graphics, int screenWidth, float alpha,
			Operation<Void> original) {
		// 바닐라 버튼 첫 줄 = height / 4 + 48
		TitleArt.logo(graphics, screenWidth, this.height / 4 + 48, alpha);
	}

	@WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/components/SplashRenderer;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;F)V"))
	private void mayhem$splash(SplashRenderer splash, GuiGraphicsExtractor graphics, int screenWidth, Font font, float alpha,
			Operation<Void> original) {
	}
}