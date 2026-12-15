package com.mayhem.mobility;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.network.AirJumpPayload;
import com.mayhem.skill.ModSounds;
import com.mayhem.skill.Skills;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Player;

/**
 * 공중 점프(더블 점프). 속성 {@code mayhem:air_jumps} = 땅에 닿기 전 추가로 뛸 수 있는 횟수(클라이언트에 동기화).
 * 이동은 바닐라처럼 클라이언트가 처리하고(즉시 반응), 서버는 횟수를 검사해 낙하 거리를 초기화하고 효과를 낸다.
 * 땅·물·사다리에 닿으면 횟수가 돌아온다.
 */
public final class AirJump {
	public static final Holder<Attribute> ATTRIBUTE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("air_jumps"),
			new RangedAttribute("attribute.name.mayhem.air_jumps", 0.0, 0.0, 5.0).setSyncable(true));
	private static final Map<UUID, Integer> USED = ServerMemory.map();

	private AirJump() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(AirJumpPayload.TYPE, AirJumpPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(AirJumpPayload.TYPE, (payload, context) -> {
			if (!handle(context.player())) {
				Mayhem.LOGGER.debug("Rejected air jump from {}", context.player().getPlainTextName());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(player -> {
			if (canReset(player)) {
				USED.remove(player.getUUID());
			}
			if (server.getTickCount() % 10 == 0) {
				updateSafeFall(player);
			}
		}));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> USED.remove(handler.player.getUUID()));
	}

	/** 공중 점프 허용 횟수(양쪽 공용, 클라이언트는 동기화된 속성 값을 본다). */
	public static int allowed(Player player) {
		AttributeInstance instance = player.getAttribute(ATTRIBUTE);
		return instance == null ? 0 : (int) Math.floor(instance.getValue());
	}

	/** 땅·물·용암·사다리에 있으면 공중 점프 횟수를 되돌린다. */
	public static boolean canReset(Player player) {
		return player.onGround() || player.isInWater() || player.isInLava() || player.onClimbable();
	}

	/** 공중 점프를 할 수 있는 상태인지(양쪽 공용). */
	public static boolean canAirJump(Player player, int used) {
		return used < allowed(player) && !canReset(player) && !player.getAbilities().flying && !player.isFallFlying()
				&& !player.isPassenger() && !player.isSpectator() && player.isAlive();
	}

	/**
	 * 공중 점프 1회당 안전 낙하 높이 +{@value #SAFE_FALL_PER_JUMP}칸(2026-12-13): 평지에서 점프 → 공중 점프 뒤 착지해도
	 * 피해가 없게 한다(점프 강화 증강이 있으면 꼭대기가 3칸을 넘는다).
	 */
	public static final double SAFE_FALL_PER_JUMP = 2.5;
	private static final net.minecraft.resources.Identifier SAFE_FALL_ID = Mayhem.id("air_jump_safe_fall");

	private static void updateSafeFall(ServerPlayer player) {
		AttributeInstance safeFall = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SAFE_FALL_DISTANCE);
		if (safeFall == null) {
			return;
		}
		int jumps = allowed(player);
		if (jumps > 0) {
			safeFall.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(SAFE_FALL_ID,
					jumps * SAFE_FALL_PER_JUMP, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
		} else {
			safeFall.removeModifier(SAFE_FALL_ID);
		}
	}

	public static boolean handle(ServerPlayer player) {
		int used = USED.getOrDefault(player.getUUID(), 0);
		if (!canAirJump(player, used)) {
			return false;
		}
		USED.put(player.getUUID(), used + 1);
		player.resetFallDistance();
		player.level().sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY(), player.getZ(), 8, 0.3, 0.05, 0.3,
				0.02);
		Skills.sound(player, ModSounds.SKILL_AIR_JUMP, 0.6F);
		return true;
	}
}
