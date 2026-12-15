package com.mayhem.augment;

import com.mayhem.ServerMemory;
import com.mayhem.augment.effect.MobEffectEffect;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * 지속 상태 효과(mob_effect): 보유하는 동안 무한 지속 효과를 {@link #PERIOD} tick마다 다시 붙인다.
 * 조건(when)이 있는 효과는 그때마다 다시 판정해, 조건이 끝나면 무한 효과를 지우거나 낮은 레벨로 바꾼다.
 * 같은 효과가 여러 곳에서 오면 조건이 맞는 것 중 가장 높은 증폭.
 */
public final class PersistentEffects {
	public static final int PERIOD = 20;
	/** 플레이어별 효과 목록(조건 포함) */
	private static final Map<UUID, List<MobEffectEffect>> WANTED = ServerMemory.map();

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
		List<MobEffectEffect> previous = WANTED.remove(player.getUUID());
		if (previous != null) {
			previous.forEach(effect -> removeInfinite(player, effect.effect()));
		}
	}

	static void apply(ServerPlayer player, MobEffectEffect effect, boolean on) {
		if (on) {
			WANTED.computeIfAbsent(player.getUUID(), k -> new ArrayList<>()).add(effect);
		}
	}

	static void finish(ServerPlayer player) {
		refresh(player);
	}

	private static void refresh(ServerPlayer player) {
		List<MobEffectEffect> list = WANTED.get(player.getUUID());
		if (list == null || !player.isAlive()) {
			return;
		}
		Map<Holder<MobEffect>, Integer> wanted = new HashMap<>();
		Set<Holder<MobEffect>> managed = new HashSet<>();
		for (MobEffectEffect effect : list) {
			managed.add(effect.effect());
			if (effect.when().test(player)) {
				wanted.merge(effect.effect(), effect.amplifier(), Math::max);
			}
		}
		for (Holder<MobEffect> effect : managed) {
			Integer amplifier = wanted.get(effect);
			MobEffectInstance current = player.getEffect(effect);
			if (amplifier == null) {
				removeInfinite(player, effect);
				continue;
			}
			if (current != null && current.isInfiniteDuration() && current.getAmplifier() > amplifier) {
				player.removeEffect(effect);
				current = null;
			}
			if (current == null || !current.isInfiniteDuration() || current.getAmplifier() < amplifier) {
				player.addEffect(new MobEffectInstance(effect, MobEffectInstance.INFINITE_DURATION, amplifier, true, false, true));
			}
		}
	}

	private static void removeInfinite(ServerPlayer player, Holder<MobEffect> effect) {
		MobEffectInstance current = player.getEffect(effect);
		if (current != null && current.isInfiniteDuration()) {
			player.removeEffect(effect);
		}
	}
}
