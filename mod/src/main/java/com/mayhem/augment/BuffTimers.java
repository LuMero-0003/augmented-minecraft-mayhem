package com.mayhem.augment;

import com.mayhem.ServerMemory;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/** 스킬이 켜는 짧은 버프의 시작 시각(서버 tick, 메모리). scaled_attribute source가 읽는다. 저장하지 않는다. */
public final class BuffTimers {
	private static final Map<String, Map<UUID, Integer>> STARTED = ServerMemory.map();

	private BuffTimers() {
	}

	public static void mark(ServerPlayer player, String buff) {
		STARTED.computeIfAbsent(buff, k -> new HashMap<>()).put(player.getUUID(), player.level().getServer().getTickCount());
	}

	/** 버프가 켜진 뒤 지난 tick. 기록이 없으면 Integer.MAX_VALUE. */
	public static int ticksSince(ServerPlayer player, String buff) {
		Integer started = STARTED.getOrDefault(buff, Map.of()).get(player.getUUID());
		return started == null ? Integer.MAX_VALUE : player.level().getServer().getTickCount() - started;
	}
}
