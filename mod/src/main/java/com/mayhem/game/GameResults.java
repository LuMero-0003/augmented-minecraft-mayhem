package com.mayhem.game;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.PlayerAugmentData;
import com.mayhem.network.AugmentNetworking;
import com.mayhem.network.AugmentRosterPayload;
import com.mayhem.network.GameResultPayload;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Enemy;

/**
 * 결과 통계(처치·사망)를 모으고, 게임이 끝나면(ClearService.finish) 전원에게 결과 화면 패킷을 보낸다. 서버 전용.
 * 통계는 RUNNING 동안만 쌓이고 GameState에 저장된다(시작 시 초기화).
 */
public final class GameResults {
	private GameResults() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(GameResultPayload.TYPE, GameResultPayload.CODEC);
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			if (killer instanceof ServerPlayer player && player != killed) {
				if (killed instanceof ServerPlayer) {
					record(player, PlayerStats::addPlayerKill);
				} else if (killed instanceof Enemy) {
					record(player, PlayerStats::addMobKill);
				}
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				record(player, PlayerStats::addDeath);
			}
		});
	}

	public static void record(ServerPlayer player, java.util.function.UnaryOperator<PlayerStats> change) {
		GameState state = GameState.get(player.level().getServer());
		if (state.phase() == GamePhase.RUNNING) {
			state.updateStats(player.getUUID(), player.getPlainTextName(), change);
		}
	}

	/** 결과 묶음: 접속자(통계가 없어도 포함) + 통계만 있는 퇴장자. 승자 → 처치 → 이름 순. */
	public static GameResultPayload build(MinecraftServer server, Component headline) {
		GameState state = GameState.get(server);
		Map<String, PlayerStats> stats = state.stats();
		List<String> winners = state.winners();
		List<GameResultPayload.Entry> entries = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			String uuid = player.getUUID().toString();
			seen.add(uuid);
			PlayerStats s = stats.getOrDefault(uuid, PlayerStats.empty(player.getPlainTextName()));
			PlayerAugmentData data = AugmentService.data(player);
			List<AugmentRosterPayload.Owned> owned = AugmentNetworking.rosterEntry(server, player).owned();
			entries.add(new GameResultPayload.Entry(player.getPlainTextName(), winners.contains(player.getPlainTextName()),
					s.mobKills(), s.playerKills(), s.deaths(), data.level(), owned));
		}
		stats.forEach((uuid, s) -> {
			if (!seen.contains(uuid)) {
				entries.add(new GameResultPayload.Entry(s.name(), winners.contains(s.name()), s.mobKills(),
						s.playerKills(), s.deaths(), -1, List.of()));
			}
		});
		entries.sort(Comparator.comparing((GameResultPayload.Entry e) -> !e.winner())
				.thenComparing(e -> -(e.mobKills() + e.playerKills() * 5)).thenComparing(GameResultPayload.Entry::name));
		return new GameResultPayload(headline, state.battleRoyale(), state.elapsedTicks(), entries);
	}

	public static void broadcast(MinecraftServer server, Component headline) {
		GameResultPayload payload = build(server, headline);
		Mayhem.LOGGER.info("Game result: {} players, {} ticks", payload.players().size(), payload.durationTicks());
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (ServerPlayNetworking.canSend(player, GameResultPayload.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}
}
