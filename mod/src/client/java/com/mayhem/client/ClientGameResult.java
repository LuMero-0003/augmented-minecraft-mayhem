package com.mayhem.client;

import com.mayhem.client.screen.GameResultScreen;
import com.mayhem.network.GameResultPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;

/** 결과 패킷을 받으면 결과 화면을 연다. 사망 화면이 떠 있으면(마지막 사망으로 끝난 배틀로얄) 부활 뒤에 연다. */
public final class ClientGameResult {
	private static GameResultPayload pending;

	private ClientGameResult() {
	}

	public static void receive(Minecraft minecraft, GameResultPayload payload) {
		pending = payload;
		tick(minecraft);
	}

	public static void tick(Minecraft minecraft) {
		if (pending == null || minecraft.player == null || minecraft.gui.screen() instanceof DeathScreen
				|| !minecraft.player.isAlive()) {
			return;
		}
		GameResultPayload payload = pending;
		pending = null;
		minecraft.gui.setScreen(new GameResultScreen(payload));
	}

	public static void reset() {
		pending = null;
	}
}
