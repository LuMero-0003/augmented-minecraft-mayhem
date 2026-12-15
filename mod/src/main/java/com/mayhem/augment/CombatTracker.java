package com.mayhem.augment;

import com.mayhem.ServerMemory;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * A6: 최근 전투 여부(서버 전용). 생명체에게 맞았거나 생명체를 때린 뒤 {@link #COMBAT_TICKS} 동안은 전투 중이다.
 * 전투 중에는 새 증강 후보를 열거나 고를 수 없다. 저장하지 않는다.
 */
public final class CombatTracker {
	/** 5초(임시 값) */
	public static final int COMBAT_TICKS = 100;
	private static final Map<UUID, Integer> LAST_COMBAT = ServerMemory.map();
	/** 다른 플레이어와 주고받은 마지막 피해(방랑자 배틀로얄 단계) */
	private static final Map<UUID, Integer> LAST_PLAYER_COMBAT = ServerMemory.map();

	private CombatTracker() {
	}

	public static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (!(source.getEntity() instanceof LivingEntity attacker) || attacker == entity) {
				return;
			}
			if (entity instanceof ServerPlayer victim) {
				mark(victim);
			}
			if (attacker instanceof ServerPlayer player) {
				mark(player);
			}
			if (entity instanceof ServerPlayer victim && attacker instanceof ServerPlayer player) {
				int now = player.level().getServer().getTickCount();
				LAST_PLAYER_COMBAT.put(victim.getUUID(), now);
				LAST_PLAYER_COMBAT.put(player.getUUID(), now);
			}
		});
	}

	public static void mark(ServerPlayer player) {
		LAST_COMBAT.put(player.getUUID(), player.level().getServer().getTickCount());
	}

	/** 남은 전투 시간(tick). 0이면 전투 중이 아니다. */
	public static int remaining(ServerPlayer player) {
		Integer last = LAST_COMBAT.get(player.getUUID());
		if (last == null) {
			return 0;
		}
		return Math.max(0, last + COMBAT_TICKS - player.level().getServer().getTickCount());
	}

	/** 마지막 전투 이후 지난 tick. 전투 기록이 없으면 Integer.MAX_VALUE. */
	public static int ticksSince(ServerPlayer player) {
		Integer last = LAST_COMBAT.get(player.getUUID());
		return last == null ? Integer.MAX_VALUE : player.level().getServer().getTickCount() - last;
	}

	public static boolean inCombat(ServerPlayer player) {
		return remaining(player) > 0;
	}

	/** 다른 플레이어와 피해를 주고받은 뒤 {@link #COMBAT_TICKS} 안인지 */
	public static boolean inPlayerCombat(ServerPlayer player) {
		Integer last = LAST_PLAYER_COMBAT.get(player.getUUID());
		return last != null && player.level().getServer().getTickCount() - last < COMBAT_TICKS;
	}

	public static void clear(ServerPlayer player) {
		LAST_PLAYER_COMBAT.remove(player.getUUID());
		LAST_COMBAT.remove(player.getUUID());
	}
}
