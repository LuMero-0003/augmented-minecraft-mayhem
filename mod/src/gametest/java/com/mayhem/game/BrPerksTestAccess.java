package com.mayhem.game;

import net.minecraft.server.level.ServerPlayer;

/** 테스트에서 위장 정지 tick을 읽는다. */
public final class BrPerksTestAccess {
	private BrPerksTestAccess() {
	}

	public static int idleTicks(ServerPlayer player) {
		return BrPerks.idleTicks(player);
	}
}
