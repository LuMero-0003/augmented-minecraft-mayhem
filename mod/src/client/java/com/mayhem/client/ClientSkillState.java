package com.mayhem.client;

import com.mayhem.client.fx.MayhemSounds;
import com.mayhem.network.ActiveStatePayload;
import com.mayhem.network.UseActivePayload;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * 액티브 슬롯(3칸, 위치 고정)과 보관함 표시 상태. 쿨다운은 서버가 보낸 남은 tick을 받은 뒤 클라이언트 tick으로 줄여 표시만 한다(판정은 서버).
 */
public final class ClientSkillState {
	private static List<ActiveStatePayload.Slot> slots = List.of();
	private static List<ActiveStatePayload.Slot> storage = List.of();
	private static boolean combat;
	private static int[] remaining = new int[0];
	private static int[] storageRemaining = new int[0];
	/** 쿨다운이 끝난 직후 강조 표시용 남은 tick */
	private static int[] readyFlash = new int[0];
	/** 상태를 받을 때마다 증가(화면이 바뀐 것을 알아챔) */
	private static int version;

	private ClientSkillState() {
	}

	public static void apply(ActiveStatePayload payload) {
		slots = payload.slots();
		storage = payload.storage();
		combat = payload.combat();
		remaining = slots.stream().mapToInt(ActiveStatePayload.Slot::remaining).toArray();
		storageRemaining = storage.stream().mapToInt(ActiveStatePayload.Slot::remaining).toArray();
		readyFlash = new int[slots.size()];
		version++;
	}

	public static void reset() {
		slots = List.of();
		storage = List.of();
		combat = false;
		remaining = new int[0];
		storageRemaining = new int[0];
		readyFlash = new int[0];
		version++;
	}

	/** 슬롯 3칸(빈 칸은 {@link ActiveStatePayload.Slot#isEmpty()}). 아직 받지 않았으면 빈 목록. */
	public static List<ActiveStatePayload.Slot> slots() {
		return slots;
	}

	public static List<ActiveStatePayload.Slot> storage() {
		return storage;
	}

	public static boolean hasAny() {
		return !storage.isEmpty() || slots.stream().anyMatch(slot -> !slot.isEmpty());
	}

	public static long filledSlots() {
		return slots.stream().filter(slot -> !slot.isEmpty()).count();
	}

	public static boolean inCombat() {
		return combat;
	}

	public static int version() {
		return version;
	}

	public static int remaining(int slot) {
		return slot < remaining.length ? remaining[slot] : 0;
	}

	public static int storageRemaining(int index) {
		return index < storageRemaining.length ? storageRemaining[index] : 0;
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
		for (int i = 0; i < storageRemaining.length; i++) {
			if (storageRemaining[i] > 0) {
				storageRemaining[i]--;
			}
		}
	}

	/** 키 입력: 빈 칸이면 무시, 쿨다운 중이면 거절음만 내고 보내지 않는다. */
	public static void use(int slot) {
		if (slot >= slots.size() || slots.get(slot).isEmpty()) {
			return;
		}
		if (remaining(slot) > 0) {
			MayhemSounds.denied();
			return;
		}
		ClientPlayNetworking.send(new UseActivePayload(slot));
	}
}
