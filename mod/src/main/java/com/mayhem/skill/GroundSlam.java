package com.mayhem.skill;

import com.mayhem.ServerMemory;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * 충격파(2026-12-12): 앞쪽 공중으로 도약 → 정점 부근에서 아래로 내리꽂기 → 착지한 자리에서 범위 피해.
 * 플레이어 이동은 클라이언트가 계산하므로 서버는 속도 패킷으로 밀고, 시간({@link #DIVE_TICK})으로 내리꽂고,
 * 착지는 서버가 아는 {@code onGround}(또는 물·사다리, {@link #MAX_TICKS} 초과)로 판정한다. 상태는 메모리.
 */
public final class GroundSlam {
	/** 도약 속도: 수평(시선 방향) · 위. */
	static final double LEAP_FORWARD = 0.9;
	static final double LEAP_UP = 0.85;
	/** 이 tick에 아래로 내리꽂는다(위 속도 0.85면 정점이 약 10 tick). */
	static final int DIVE_TICK = 8;
	static final double DIVE_SPEED = 1.6;
	/** 착지 판정을 시작하는 tick(도약 직후 아직 땅에 붙어 있는 순간 제외)과 최대 대기. */
	static final int MIN_TICKS = 4;
	public static final int MAX_TICKS = 60;

	private record Pending(long start, float power, boolean dived) {
	}

	private static final Map<UUID, Pending> PENDING = ServerMemory.map();
	private static BiConsumer<ServerPlayer, Float> slam = (player, power) -> {
	};

	private GroundSlam() {
	}

	/** onSlam = 착지 순간의 범위 피해·연출(Skills.shockwaveSlam). 트리거 연쇄 없이 실행된다. */
	public static void register(BiConsumer<ServerPlayer, Float> onSlam) {
		slam = onSlam;
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (PENDING.isEmpty()) {
				return;
			}
			PENDING.entrySet().removeIf(entry -> {
				ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
				if (player == null || !player.isAlive()) {
					return true;
				}
				Pending pending = entry.getValue();
				long age = player.level().getGameTime() - pending.start();
				if (age < 0) {
					return true;
				}
				boolean landed = age >= MIN_TICKS && (player.onGround() || player.isInWater() || player.onClimbable());
				if (landed || age > MAX_TICKS) {
					// 착지 판정과 낙하 피해 처리 순서가 어긋나도 맞지 않게, 착지 순간에 낙하 거리를 지우고 보호를 다시 건다
					// (FallGuard는 다시 건 뒤 최소 5 tick 유지, 아직 공중이면 실제 착지까지).
					player.resetFallDistance();
					FallGuard.protect(player);
					SkillService.runGuarded(() -> slam.accept(player, pending.power()));
					return true;
				}
				if (!pending.dived() && age >= DIVE_TICK) {
					Vec3 motion = player.getDeltaMovement();
					push(player, new Vec3(motion.x * 0.5, -DIVE_SPEED, motion.z * 0.5));
					entry.setValue(new Pending(pending.start(), pending.power(), true));
				}
				return false;
			});
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PENDING.remove(handler.player.getUUID()));
	}

	/** 앞쪽 공중으로 도약시키고 착지를 기다린다. 이미 도약 중이면 거부. */
	public static boolean leap(ServerPlayer player, float power) {
		if (PENDING.containsKey(player.getUUID())) {
			return false;
		}
		Vec3 look = player.getLookAngle().multiply(1, 0, 1);
		Vec3 forward = look.lengthSqr() < 1.0E-4 ? Vec3.ZERO : look.normalize().scale(LEAP_FORWARD);
		push(player, forward.add(0, LEAP_UP, 0));
		FallGuard.protect(player);
		PENDING.put(player.getUUID(), new Pending(player.level().getGameTime(), power, false));
		return true;
	}

	private static void push(ServerPlayer player, Vec3 motion) {
		player.setDeltaMovement(motion);
		player.connection.send(new ClientboundSetEntityMotionPacket(player));
	}
}
