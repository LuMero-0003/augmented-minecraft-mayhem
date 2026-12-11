package com.mayhem.client.mobility;

import com.mayhem.mobility.AirJump;
import com.mayhem.network.AirJumpPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** 공중에서 점프 키를 새로 누르면 바로 뛰고(클라이언트 이동), 서버에 알린다. */
public final class AirJumpClient {
	private static boolean wasDown;
	private static int used;
	/**
	 * 직전 tick 끝에 공중이었는지. 이 tick은 바닐라 점프 뒤(END_CLIENT_TICK)에 돌기 때문에, 땅에서 누른 점프 키도
	 * 이 시점에는 공중으로 보인다. 직전 tick부터 공중이었을 때만 공중 점프로 친다.
	 */
	private static boolean airborneLastTick;

	private AirJumpClient() {
	}

	public static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			wasDown = false;
			used = 0;
			airborneLastTick = false;
			return;
		}
		boolean down = minecraft.options.keyJump.isDown();
		if (AirJump.canReset(player)) {
			used = 0;
		} else if (down && !wasDown && airborneLastTick && minecraft.gui.screen() == null && AirJump.canAirJump(player, used)
				&& ClientPlayNetworking.canSend(AirJumpPayload.TYPE)) {
			used++;
			player.jumpFromGround();
			ClientPlayNetworking.send(AirJumpPayload.INSTANCE);
		}
		wasDown = down;
		airborneLastTick = !AirJump.canReset(player);
	}
}
