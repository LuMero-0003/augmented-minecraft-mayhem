package com.mayhem.game;

import com.mayhem.ServerMemory;
import com.mayhem.network.MinimapPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/**
 * 미니맵(2026-12-14, 관리자 켜기/끄기 {@link MatchSettings#minimap()}). 서버는 보여도 되는 위치만 보낸다:
 * 야생은 같은 차원 반경 {@link #WILD_RADIUS}칸 안 다른 플레이어, 배틀로얄은 팀원만(적 위치는 보내지 않는다).
 */
public final class Minimap {
	public static final int WILD_RADIUS = 100;
	private static final Map<UUID, Boolean> SENT_OFF = ServerMemory.map();

	private Minimap() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(MinimapPayload.TYPE, MinimapPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 10 == 0) {
				syncAll(server);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SENT_OFF.remove(handler.player.getUUID()));
	}

	public static void syncAll(MinecraftServer server) {
		boolean on = MatchSettings.get(server).minimap();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!ServerPlayNetworking.canSend(player, MinimapPayload.TYPE)) {
				continue;
			}
			if (!on) {
				// 꺼진 상태는 한 번만 보낸다
				if (SENT_OFF.put(player.getUUID(), true) == null) {
					ServerPlayNetworking.send(player, MinimapPayload.OFF);
				}
				continue;
			}
			SENT_OFF.remove(player.getUUID());
			ServerPlayNetworking.send(player, view(server, player));
		}
	}

	public static MinimapPayload view(MinecraftServer server, ServerPlayer viewer) {
		GameState state = GameState.get(server);
		boolean br = state.battleRoyale() && state.phase() != GamePhase.LOBBY;
		List<MinimapPayload.Marker> markers = new ArrayList<>();
		for (ServerPlayer other : server.getPlayerList().getPlayers()) {
			if (other == viewer || other.level() != viewer.level() || other.gameMode() == GameType.SPECTATOR) {
				continue;
			}
			boolean visible = br ? BrTeams.teammates(viewer, other)
					: other.distanceToSqr(viewer) <= (double) WILD_RADIUS * WILD_RADIUS;
			if (visible) {
				int color = other.getTeamColor() != 0xFFFFFF ? 0xFF000000 | other.getTeamColor() : 0xFF55FF55;
				markers.add(new MinimapPayload.Marker(other.getPlainTextName(), other.getBlockX(), other.getBlockZ(), color));
			}
		}
		double nextSize = 0;
		List<MinimapPayload.Point> supplies = new ArrayList<>();
		if (br) {
			BattleRoyaleSettings settings = state.battleRoyaleSettings();
			int started = state.battleRoyaleRun().shrinksStarted();
			var border = server.overworld().getWorldBorder();
			// 줄어드는 중이면 이번 목표, 아니면 다음 축소 뒤 크기
			nextSize = border.getLerpTarget() < border.getSize() - 0.01 ? border.getLerpTarget()
					: started < settings.phases() ? settings.sizeAfter(started) : border.getSize();
			for (BlockPos pos : BrRewards.supplies(server)) {
				supplies.add(new MinimapPayload.Point(pos.getX(), pos.getY(), pos.getZ()));
			}
		}
		return new MinimapPayload(true, br, nextSize, markers, supplies);
	}
}