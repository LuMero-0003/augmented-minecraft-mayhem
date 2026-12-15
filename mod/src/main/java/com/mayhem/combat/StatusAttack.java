package com.mayhem.combat;

import com.mayhem.ServerMemory;
import com.mayhem.augment.ModAttributes;
import com.mayhem.network.StatusAttackPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;

/**
 * 상태창(2026-12-14): 바닐라가 공격력을 클라이언트에 보내지 않으므로 서버가 10 tick마다 근처 생명체의 공격력을 보낸다.
 * 상태창! 증강이 있으면 {@link #RANGE}칸 안 전부, 없어도 자기 소환수·길들인 동물({@link #PET_RANGE}칸)은 보낸다
 * (주인에게만 보이는 동물 상태창, 클라이언트 StatusWindowClient).
 */
public final class StatusAttack {
	public static final double RANGE = 32;
	public static final double PET_RANGE = 48;
	private static final Map<UUID, StatusAttackPayload> LAST_SENT = ServerMemory.map();

	private StatusAttack() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(StatusAttackPayload.TYPE, StatusAttackPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 10 == 0) {
				server.getPlayerList().getPlayers().forEach(StatusAttack::send);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST_SENT.remove(handler.player.getUUID()));
	}

	public static boolean ownedBy(LivingEntity entity, ServerPlayer player) {
		if (entity instanceof OwnableEntity ownable && ownable.getOwnerReference() != null
				&& player.getUUID().equals(ownable.getOwnerReference().getUUID())) {
			return true;
		}
		com.mayhem.pet.Companion companion = com.mayhem.pet.Companion.of(entity);
		return companion != null && player.getUUID().equals(companion.owner());
	}

	private static void send(ServerPlayer player) {
		boolean window = ModAttributes.value(player, ModAttributes.STATUS_WINDOW) > 0;
		double radius = window ? Math.max(RANGE, PET_RANGE) : PET_RANGE;
		List<Integer> ids = new ArrayList<>();
		List<Float> attack = new ArrayList<>();
		List<Integer> pets = new ArrayList<>();
		if (!player.isSpectator()) {
			for (LivingEntity entity : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius),
					e -> e != player && e.isAlive() && !(e instanceof ArmorStand))) {
				if (ids.size() >= StatusAttackPayload.MAX) {
					break;
				}
				boolean pet = ownedBy(entity, player);
				if (!pet && (!window || entity.distanceTo(player) > RANGE)) {
					continue;
				}
				ids.add(entity.getId());
				attack.add(entity.getAttribute(Attributes.ATTACK_DAMAGE) == null ? 0F
						: (float) entity.getAttributeValue(Attributes.ATTACK_DAMAGE));
				if (pet) {
					pets.add(entity.getId());
				}
			}
		}
		StatusAttackPayload payload = new StatusAttackPayload(ids, attack, pets);
		StatusAttackPayload last = LAST_SENT.get(player.getUUID());
		if ((last == null ? ids.isEmpty() : payload.equals(last)) || !ServerPlayNetworking.canSend(player, StatusAttackPayload.TYPE)) {
			return;
		}
		LAST_SENT.put(player.getUUID(), payload);
		ServerPlayNetworking.send(player, payload);
	}
}
