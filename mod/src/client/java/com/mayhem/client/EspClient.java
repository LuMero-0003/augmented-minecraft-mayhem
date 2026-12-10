package com.mayhem.client;

import com.mayhem.network.EspPayload;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.world.entity.Entity;

/** 서버가 알려준 ESP 대상(엔티티 id)을 바닐라 발광 테두리로 표시한다(mixin/MinecraftGlowingMixin). */
public final class EspClient {
	private static IntSet ids = new IntOpenHashSet();

	private EspClient() {
	}

	public static void apply(EspPayload payload) {
		ids = new IntOpenHashSet(payload.entityIds());
	}

	public static void reset() {
		ids = new IntOpenHashSet();
	}

	public static boolean glowing(Entity entity) {
		return !ids.isEmpty() && ids.contains(entity.getId());
	}
}
