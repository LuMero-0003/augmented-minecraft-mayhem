package com.mayhem.client;

import com.mayhem.network.LootSensePayload;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;

/** 서버가 알려준 미개봉 전리품 상자를 벽 너머로 보이는 금색 테두리로 표시한다(바닐라 tick 기즈모). */
public final class LootSenseClient {
	private static final int COLOR = 0xFFFFC94A;
	private static List<BlockPos> positions = List.of();

	private LootSenseClient() {
	}

	public static void apply(LootSensePayload payload) {
		positions = List.copyOf(payload.positions());
	}

	public static List<BlockPos> positions() {
		return positions;
	}

	public static void reset() {
		positions = List.of();
	}

	public static void tick(Minecraft minecraft) {
		if (positions.isEmpty() || minecraft.level == null) {
			return;
		}
		try (var collection = minecraft.collectPerTickGizmos()) {
			for (BlockPos pos : positions) {
				Gizmos.cuboid(pos, GizmoStyle.stroke(COLOR, 2.0F)).setAlwaysOnTop();
			}
		}
	}
}
