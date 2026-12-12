package com.mayhem.cheat;

import com.mayhem.augment.ModAttributes;
import com.mayhem.game.GamePhase;
import com.mayhem.game.GameState;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 치트 시너지 3단계(배틀로얄) 위치 공개: {@code mayhem:cheat_reveal}이 있는 생존 플레이어의 좌표를
 * {@link #INTERVAL}마다 전체 채팅으로 알린다. 배틀로얄 진행 중에만.
 */
public final class PositionReveal {
	public static final int INTERVAL = 6000;

	private PositionReveal() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(PositionReveal::tick);
	}

	private static void tick(MinecraftServer server) {
		GameState state = GameState.get(server);
		if (!state.battleRoyale() || state.phase() != GamePhase.RUNNING || state.elapsedTicks() <= 0
				|| state.elapsedTicks() % INTERVAL != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !player.isAlive() || ModAttributes.value(player, ModAttributes.CHEAT_REVEAL) <= 0) {
				continue;
			}
			server.getPlayerList().broadcastSystemMessage(Component.translatable("mayhem.cheat.reveal",
					player.getDisplayName(), player.getBlockX(), player.getBlockY(), player.getBlockZ(),
					player.level().dimension().identifier().toString()).withStyle(ChatFormatting.RED), false);
		}
	}
}
