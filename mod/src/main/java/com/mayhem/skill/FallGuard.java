package com.mayhem.skill;

import com.mayhem.ServerMemory;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;

/**
 * 이동 스킬(돌진) 뒤 착지할 때까지 낙하 피해를 막는다. 땅·물·사다리에 닿으면(시작 후 {@link #MIN_TICKS} 뒤) 또는
 * {@link #MAX_TICKS}가 지나면 끝난다. 상태는 메모리(서버 tick 기준).
 */
public final class FallGuard {
	static final int MIN_TICKS = 5;
	public static final int MAX_TICKS = 200;
	/** 플레이어 → 시작 tick */
	private static final Map<UUID, Long> GUARDED = ServerMemory.map();

	private FallGuard() {
	}

	public static void register() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
				!(entity instanceof ServerPlayer player && source.is(DamageTypeTags.IS_FALL) && isGuarded(player)));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (GUARDED.isEmpty()) {
				return;
			}
			GUARDED.entrySet().removeIf(entry -> {
				ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
				if (player == null) {
					return true;
				}
				long age = player.level().getGameTime() - entry.getValue();
				boolean landed = age >= MIN_TICKS && (player.onGround() || player.isInWater() || player.onClimbable());
				return age < 0 || age > MAX_TICKS || landed || !player.isAlive();
			});
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> GUARDED.remove(handler.player.getUUID()));
	}

	public static void protect(ServerPlayer player) {
		GUARDED.put(player.getUUID(), player.level().getGameTime());
		player.resetFallDistance();
	}

	public static boolean isGuarded(ServerPlayer player) {
		return GUARDED.containsKey(player.getUUID());
	}
}
