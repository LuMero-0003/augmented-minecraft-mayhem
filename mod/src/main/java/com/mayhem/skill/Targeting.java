package com.mayhem.skill;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.effect.ActiveEffect;
import com.mayhem.network.SkillAimConfirmPayload;
import com.mayhem.network.SkillAimPayload;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 지점 지정 스킬(2026-12-13, 눈보라): 액티브 키를 누르면 바로 시전하지 않고 조준 상태가 된다. 클라이언트가 시선 지점에 범위 원을 그리고,
 * 좌클릭하면 확정(C2S {@link SkillAimConfirmPayload}), 같은 키를 다시 누르면 취소. {@link #AIM_TICKS} 동안 확정하지 않으면 취소.
 * 지점은 서버가 확정 순간의 시선으로 계산한다(클라이언트 좌표를 믿지 않음). 쿨다운은 확정할 때 시작한다.
 */
public final class Targeting {
	public static final int AIM_TICKS = 200;
	/** 스킬 id → (반경, 최대 거리) */
	private static final Map<String, float[]> TARGETED = Map.of(
			"blizzard", new float[] {(float) com.mayhem.combat.Frost.BLIZZARD_RADIUS, (float) com.mayhem.combat.Frost.BLIZZARD_RANGE},
			"gravity_well", new float[] {(float) ExtraSkills.GRAVITY_RADIUS, (float) ExtraSkills.GRAVITY_RANGE},
			"vine_snare", new float[] {(float) VineSnare.RADIUS, (float) VineSnare.RANGE});

	private record Aim(Identifier augment, ActiveEffect effect, float scale, int expires) {
	}

	private static final Map<UUID, Aim> AIMS = ServerMemory.map();

	private Targeting() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(SkillAimPayload.TYPE, SkillAimPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SkillAimConfirmPayload.TYPE, SkillAimConfirmPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(SkillAimConfirmPayload.TYPE, (payload, context) -> confirm(context.player()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> AIMS.remove(handler.player.getUUID()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (AIMS.isEmpty()) {
				return;
			}
			int now = server.getTickCount();
			AIMS.entrySet().removeIf(entry -> {
				ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
				if (player == null) {
					return true;
				}
				if (now >= entry.getValue().expires() || !player.isAlive()) {
					send(player, SkillAimPayload.STOP);
					return true;
				}
				return false;
			});
		});
	}

	public static boolean targeted(String skill) {
		return TARGETED.containsKey(skill);
	}

	/** 액티브 키: 조준 시작, 이미 그 스킬을 조준 중이면 취소. */
	static void toggle(ServerPlayer player, Identifier augment, ActiveEffect effect, float scale) {
		Aim current = AIMS.get(player.getUUID());
		if (current != null && current.augment().equals(augment)) {
			AIMS.remove(player.getUUID());
			send(player, SkillAimPayload.STOP);
			return;
		}
		float[] shape = TARGETED.get(effect.skill());
		AIMS.put(player.getUUID(), new Aim(augment, effect, scale, player.level().getServer().getTickCount() + AIM_TICKS));
		send(player, new SkillAimPayload(true, shape[0] * (TARGETED.containsKey(effect.skill()) ? 1 : scale), shape[1], AIM_TICKS));
	}

	private static void confirm(ServerPlayer player) {
		Aim aim = AIMS.remove(player.getUUID());
		if (aim == null) {
			return;
		}
		send(player, SkillAimPayload.STOP);
		float[] shape = TARGETED.get(aim.effect().skill());
		BlockPos pos = point(player, shape[1]);
		if (!SkillService.runTargeted(player, aim.augment(), aim.effect(), aim.scale(), pos)) {
			Mayhem.LOGGER.debug("{} targeted skill {} rejected", player.getPlainTextName(), aim.augment());
		}
	}

	/** 시선이 닿는 블록 위(없으면 최대 거리 지점 아래 바닥) */
	static BlockPos point(ServerPlayer player, double range) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(range));
		HitResult hit = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Vec3 at = hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
		BlockPos pos = BlockPos.containing(at.x, at.y + 0.01, at.z);
		for (int i = 0; i < 16 && pos.getY() > player.level().getMinY() && player.level().getBlockState(pos.below()).isAir(); i++) {
			pos = pos.below();
		}
		return pos;
	}

	private static void send(ServerPlayer player, SkillAimPayload payload) {
		if (ServerPlayNetworking.canSend(player, SkillAimPayload.TYPE)) {
			ServerPlayNetworking.send(player, payload);
		}
	}

	public static void init() {
	}
}