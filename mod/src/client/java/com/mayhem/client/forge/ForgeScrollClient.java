package com.mayhem.client.forge;

import com.mayhem.network.ForgeSwitchPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.contents.TranslatableContents;

/** 간이 대장간 화면(제목 키 mayhem.forge.mode.*)에서 휠 위 = 이전 기능, 아래 = 다음 기능. 판정·열기는 서버. */
public final class ForgeScrollClient {
	private static final String TITLE_PREFIX = "mayhem.forge.mode.";

	private ForgeScrollClient() {
	}

	public static void init() {
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (isForgeScreen(screen)) {
				ScreenMouseEvents.allowMouseScroll(screen).register((s, mouseX, mouseY, horizontal, vertical) -> {
					if (vertical == 0 || !ClientPlayNetworking.canSend(ForgeSwitchPayload.TYPE)) {
						return true;
					}
					ClientPlayNetworking.send(new ForgeSwitchPayload(vertical < 0));
					return false;
				});
			}
		});
	}

	static boolean isForgeScreen(Screen screen) {
		return screen instanceof AbstractContainerScreen<?> && screen.getTitle().getContents() instanceof TranslatableContents contents
				&& contents.getKey().startsWith(TITLE_PREFIX);
	}
}
