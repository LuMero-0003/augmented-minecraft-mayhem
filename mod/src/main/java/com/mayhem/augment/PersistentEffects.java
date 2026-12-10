package com.mayhem.augment;

import com.mayhem.augment.effect.MobEffectEffect;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * mob_effect 효과: 보유하는 동안 무한 지속 상태 효과를 유지한다.
 * 우유·사망 등으로 지워지면 {@link #PERIOD} tick마다 다시 붙인다. 끌 때는 무한 지속인 것만 지운다.
 */
public final class PersistentEffects {
	public static final int PERIOD = 20;
	/** 플레이어별 유지할 효과 → 증폭. 같은 효과가 여러 곳에서 오면 가장 높은 증폭. */
	private static final Map<UUID, Map<Holder<MobEffect>, Integer>> WANTED = new HashMap<>();

	private PersistentEffects() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD == 0) {
				server.getPlayerList().getPlayers().forEach(PersistentEffects::refresh);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> WANTED.remove(handler.player.getUUID()));
	}

	/** applyEffects가 효과마다 부른다. 처음 부르는 효과는 begin에서 비운 뒤 다시 채운다. */
	static void begin(ServerPlayer player) {
		Map<Holder<MobEffect>, Integer> previous = WANTED.remove(player.getUUID());
		if (previous != null) {
			previous.keySet().forEach(effect -> removeInfinite(player, effect));
		}
	}

	static void apply(ServerPlayer player, MobEffectEffect effect, boolean on) {
		if (on) {
			WANTED.computeIfAbsent(player.getUUID(), k -> new HashMap<>()).merge(effect.effect(), effect.amplifier(), Math::max);
		}
	}

	static void finish(ServerPlayer player) {
		refresh(player);
	}

	private static void refresh(ServerPlayer player) {
		Map<Holder<MobEffect>, Integer> wanted = WANTED.get(player.getUUID());
		if (wanted == null || !player.isAlive()) {
			return;
		}
		wanted.forEach((effect, amplifier) -> {
			MobEffectInstance current = player.getEffect(effect);
			if (current == null || !current.isInfiniteDuration() || current.getAmplifier() < amplifier) {
				player.addEffect(new MobEffectInstance(effect, MobEffectInstance.INFINITE_DURATION, amplifier, true, false, true));
			}
		});
	}

	private static void removeInfinite(ServerPlayer player, Holder<MobEffect> effect) {
		MobEffectInstance current = player.getEffect(effect);
		if (current != null && current.isInfiniteDuration()) {
			player.removeEffect(effect);
		}
	}
}
