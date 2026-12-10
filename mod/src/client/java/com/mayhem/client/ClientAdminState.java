package com.mayhem.client;

import com.mayhem.client.screen.AdminScreen;
import com.mayhem.network.AdminActionPayload;
import com.mayhem.network.AdminStatePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** 관리자 메뉴 열기·갱신. 서버가 관리자에게만 상태를 보내므로 권한 판정은 서버에 맡긴다. */
public final class ClientAdminState {
	private ClientAdminState() {
	}

	public static void requestOpen() {
		ClientPlayNetworking.send(new AdminActionPayload(AdminActionPayload.Action.REQUEST_STATE, 1, "",
				java.util.Optional.empty(), java.util.Optional.empty()));
	}

	public static void apply(AdminStatePayload payload) {
		Minecraft minecraft = Minecraft.getInstance();
		Screen current = minecraft.gui.screen();
		if (current instanceof AdminScreen screen) {
			screen.update(payload);
		} else if (payload.open() && current == null) {
			minecraft.gui.setScreen(new AdminScreen(payload));
		}
	}
}
