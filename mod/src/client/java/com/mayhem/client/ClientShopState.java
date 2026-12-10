package com.mayhem.client;

import com.mayhem.client.screen.ShopScreen;
import com.mayhem.network.ShopActionPayload;
import com.mayhem.network.ShopStatePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

/** 상점 열기 요청과 서버 응답 처리. */
public final class ClientShopState {
	private ClientShopState() {
	}

	public static void requestOpen() {
		ClientPlayNetworking.send(new ShopActionPayload(ShopActionPayload.Action.OPEN,
				Identifier.withDefaultNamespace("none")));
	}

	public static void apply(ShopStatePayload payload) {
		Minecraft minecraft = Minecraft.getInstance();
		Screen current = minecraft.gui.screen();
		if (current instanceof ShopScreen screen) {
			screen.update(payload);
		} else if (payload.open() && current == null) {
			minecraft.gui.setScreen(new ShopScreen(payload));
		}
	}
}
