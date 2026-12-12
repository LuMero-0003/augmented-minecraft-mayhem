package com.mayhem.client.fx;

import com.mayhem.client.mixin.InterpolationStepsAccessor;
import com.mayhem.combat.TimeWarp;
import com.mayhem.network.TimeWarpPayload;
import com.mayhem.network.TimeZonesPayload;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.AbstractInterpolationHandler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * 시간 감속 클라이언트 쪽(2026-12-13).
 * <ul>
 * <li>감속을 받은 내 클라이언트: 서버가 보낸 배율로 클라이언트 tick 속도를 늦춰 화면 전체가 느리게 돈다. 들어가고 나갈 때
 * {@link #BLEND_TICKS} tick에 걸쳐 바꾼다. 원래 속도는 늦추기 시작할 때 기억해 둔다.</li>
 * <li>소리: 감속 중 새로 나는 소리의 음높이를 √배율만큼 낮춘다(배경음악·UI 제외, SoundEngineTimeWarpMixin).</li>
 * <li>보간: 영역(S2C time_zones) 안의 플레이어가 아닌 생명체는 위치 보간 길이를 1/배율배로 늘려, 띄엄띄엄 움직이는 느린 개체를
 * 부드럽게 보인다. 영역을 벗어나면 원래 길이로 돌린다.</li>
 * </ul>
 */
public final class TimeWarpClient {
	public static final int BLEND_TICKS = 6;
	private static final int MAX_STEPS = 12;
	private static float target = 1F;
	private static float current = 1F;
	private static float baseRate = -1F;
	private static List<TimeZonesPayload.Zone> zones = List.of();
	/** 보간 길이를 바꾼 개체 → 원래 길이 */
	private static final Map<Entity, Integer> STRETCHED = new WeakHashMap<>();

	private TimeWarpClient() {
	}

	public static void receive(TimeWarpPayload payload) {
		target = Math.max(0.05F, Math.min(1F, payload.factor()));
	}

	public static void receiveZones(TimeZonesPayload payload) {
		zones = List.copyOf(payload.zones());
	}

	public static void tick(Minecraft client) {
		if (client.level == null) {
			return;
		}
		stretchInterpolation(client);
		if (current == target) {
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

	/** 새로 재생하는 소리의 음높이 배율(감속 중인 나에게만). */
	public static float pitchScale(SoundInstance sound) {
		if (current >= 1F || sound.getSource() == SoundSource.MUSIC || sound.getSource() == SoundSource.UI) {
			return 1F;
		}
		return (float) Math.sqrt(current);
	}

	private static void stretchInterpolation(Minecraft client) {
		if (zones.isEmpty() && STRETCHED.isEmpty()) {
			return;
		}
		Map<Entity, Float> inside = new WeakHashMap<>();
		for (TimeZonesPayload.Zone zone : zones) {
			Entity owner = client.level.getEntity(zone.owner());
			if (owner == null) {
				continue;
			}
			double radiusSq = zone.radius() * zone.radius();
			for (Entity e : client.level.getEntities(owner, owner.getBoundingBox().inflate(zone.radius()),
					e -> e instanceof LivingEntity && !(e instanceof Player) && e.distanceToSqr(owner) <= radiusSq)) {
				inside.merge(e, zone.ratio(), Math::min);
			}
		}
		STRETCHED.entrySet().removeIf(entry -> {
			if (inside.containsKey(entry.getKey())) {
				return false;
			}
			if (entry.getKey().getInterpolation() instanceof AbstractInterpolationHandler handler) {
				((InterpolationStepsAccessor) handler).mayhem$setInterpolationSteps(entry.getValue());
			}
			return true;
		});
		inside.forEach((e, ratio) -> {
			if (e.getInterpolation() instanceof AbstractInterpolationHandler handler) {
				InterpolationStepsAccessor access = (InterpolationStepsAccessor) handler;
				int base = STRETCHED.computeIfAbsent(e, k -> access.mayhem$getInterpolationSteps());
				access.mayhem$setInterpolationSteps(Math.min(MAX_STEPS, Math.round(base / Math.max(0.05F, ratio))));
			}
		});
	}

	public static void reset() {
		target = 1F;
		current = 1F;
		baseRate = -1F;
		zones = List.of();
		STRETCHED.clear();
	}
}
