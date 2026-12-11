package com.mayhem.client;

import com.mayhem.network.ScoutPayload;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.world.entity.Entity;

/** 정찰병: 서버가 보낸 표시 개체를 발광(적 플레이어는 붉은 테두리)으로 그린다. */
public final class ScoutClient {
	public static final int RED = 0xFF3030;
	private static IntSet ids = new IntOpenHashSet();
	private static IntSet red = new IntOpenHashSet();

	private ScoutClient() {
	}

	public static void apply(ScoutPayload payload) {
		ids = new IntOpenHashSet(payload.entityIds());
		red = new IntOpenHashSet(payload.redIds());
	}

	public static void reset() {
		ids = new IntOpenHashSet();
		red = new IntOpenHashSet();
	}

	public static boolean glowing(Entity entity) {
		return !ids.isEmpty() && ids.contains(entity.getId());
	}

	public static boolean red(Entity entity) {
		return !red.isEmpty() && red.contains(entity.getId());
	}
}
