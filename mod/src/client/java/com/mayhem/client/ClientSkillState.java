package com.mayhem.client;

import com.mayhem.client.fx.MayhemSounds;
import com.mayhem.network.ActiveStatePayload;
import com.mayhem.network.UseActivePayload;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * 액티브 슬롯 표시 상태. 쿨다운은 서버가 보낸 남은 tick을 받은 뒤 클라이언트 tick으로 줄여 표시만 한다(판정은 서버).
 */
public final class ClientSkillState {
	private static List<ActiveStatePayload.Slot> slots = List.of();
	private static int[] remaining = new int[0];
	/** 쿨다운이 끝난 직후 강조 표시용 남은 tick */
	private static int[] readyFlash = new int[0];

	private ClientSkillState() {
	}

	public static void apply(ActiveStatePayload payload) {
		slots = payload.slots();
		remaining = payload.slots().stream().mapToInt(ActiveStatePayload.Slot::remaining).toArray();
		readyFlash = new int[slots.size()];
	}

	public static void reset() {
		slots = List.of();
		remaining = new int[0];
		readyFlash = new int[0];
	}

	public static List<ActiveStatePayload.Slot> slots() {
		return slots;
	}

	public static int remaining(int slot) {
		return slot < remaining.length ? remaining[slot] : 0;
	}

	public static int readyFlash(int slot) {
		return slot < readyFlash.length ? readyFlash[slot] : 0;
	}

	public static void tick() {
		for (int i = 0; i < remaining.length; i++) {
			if (readyFlash[i] > 0) {
				readyFlash[i]--;
			}
			if (remaining[i] > 0 && --remaining[i] == 0) {
				readyFlash[i] = 12;
				MayhemSounds.cooldownReady();
			}
		}
	}

	/** 키 입력: 쿨다운 중이면 거절음만 내고 보내지 않는다. */
	public static void use(int slot) {
		if (slot >= slots.size()) {
			return;
		}
		if (remaining(slot) > 0) {
			MayhemSounds.denied();
			return;
		}
		ClientPlayNetworking.send(new UseActivePayload(slot));
	}
}
