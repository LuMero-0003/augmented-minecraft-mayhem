package com.mayhem.client.mixin;

import com.mayhem.client.ui.TitleArt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 메인화면의 바닐라 버튼(아이콘 버튼 포함) 배경을 시안 A 스타일로 그린다. 다른 화면은 그대로. */
@Mixin(AbstractButton.class)
public abstract class AbstractButtonTitleMixin {
	@Inject(method = "extractDefaultSprite", at = @At("HEAD"), cancellable = true)
	private void mayhem$titleButton(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (Minecraft.getInstance().gui.screen() instanceof TitleScreen) {
			AbstractWidget self = (AbstractWidget) (Object) this;
			TitleArt.button(graphics, self.getX(), self.getY(), self.getWidth(), self.getHeight(), self.active,
					self.isHovered() || self.isFocused(), self.getAlpha());
			ci.cancel();
		}
	}
}