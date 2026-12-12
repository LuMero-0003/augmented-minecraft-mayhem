package com.mayhem.client.fx;

import com.mayhem.combat.TimeWarp;
import com.mayhem.network.TimeWarpPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.world.TickRateManager;

/**
 * 시간 감속을 받은 내 클라이언트(2026-12-13): 서버가 보낸 배율로 클라이언트 tick 속도를 늦춰 화면 전체가 느리게 돈다.
 * 들어가고 나갈 때 {@link #BLEND_TICKS} tick에 걸쳐 바꾼다. 원래 속도는 늦추기 시작할 때 기억해 둔다.
 */
public final class TimeWarpClient {
	public static final int BLEND_TICKS = 6;
	private static float target = 1F;
	private static float current = 1F;
	private static float baseRate = -1F;

	private TimeWarpClient() {
	}

	public static void receive(TimeWarpPayload payload) {
		target = Math.max(0.05F, Math.min(1F, payload.factor()));
	}

	public static void tick(Minecraft client) {
		if (client.level == null || current == target) {
			return;
		}
		TickRateManager rates = client.level.tickRateManager();
		if (baseRate < 0) {
			baseRate = rates.tickrate();
		}
		float step = (1F - TimeWarp.RATIO) / BLEND_TICKS;
		current = current < target ? Math.min(target, current + step) : Math.max(target, current - step);
		if (current >= 1F) {
			rates.setTickRate(baseRate);
			baseRate = -1F;
		} else {
			rates.setTickRate(baseRate * current);
		}
	}

	public static void reset() {
		target = 1F;
		current = 1F;
		baseRate = -1F;
	}
}
