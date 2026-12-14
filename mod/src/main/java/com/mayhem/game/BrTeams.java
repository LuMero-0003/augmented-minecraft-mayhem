package com.mayhem.game;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.TeamColor;

/**
 * 팀 배틀로얄(2026-12-14). 팀 인원이 2 이상이면 시작 시 무작위로 고르게 나누고 바닐라 스코어보드 팀(색·아군 피해 없음·
 * 투명한 아군 보기)을 만든다. 팀원끼리는 증강 효과도 맞히지 않는다({@code Targets.canHit}). 팀 전원이 탈락하면 그 팀 탈락.
 */
public final class BrTeams {
	public static final String PREFIX = "mayhem_br_";
	private static final TeamColor[] COLORS = {TeamColor.RED, TeamColor.BLUE, TeamColor.GREEN, TeamColor.YELLOW,
			TeamColor.AQUA, TeamColor.LIGHT_PURPLE, TeamColor.GOLD, TeamColor.WHITE, TeamColor.DARK_GREEN,
			TeamColor.DARK_AQUA, TeamColor.DARK_PURPLE, TeamColor.GRAY};

	private BrTeams() {
	}

	/** 참가자를 팀 인원에 맞춰 나눈다(UUID → 팀 번호 0부터). 인원 1이면 빈 맵(개인전). */
	public static Map<String, Integer> assign(List<ServerPlayer> players, int teamSize, RandomSource random) {
		if (teamSize <= 1 || players.size() < 2) {
			return Map.of();
		}
		List<ServerPlayer> shuffled = new ArrayList<>(players);
		for (int i = shuffled.size() - 1; i > 0; i--) {
			java.util.Collections.swap(shuffled, i, random.nextInt(i + 1));
		}
		int teams = Math.max(2, (shuffled.size() + teamSize - 1) / teamSize);
		Map<String, Integer> result = new HashMap<>();
		for (int i = 0; i < shuffled.size(); i++) {
			result.put(shuffled.get(i).getStringUUID(), i % teams);
		}
		return result;
	}

	/** 스코어보드 팀을 만들고 참가자를 넣는다. */
	static void apply(MinecraftServer server, BattleRoyaleRun run) {
		clear(server);
		if (!run.teamGame()) {
			return;
		}
		Scoreboard scoreboard = server.getScoreboard();
		for (Map.Entry<String, Integer> entry : run.teams().entrySet()) {
			String name = run.names().get(entry.getKey());
			if (name == null) {
				continue;
			}
			int team = entry.getValue();
			PlayerTeam playerTeam = scoreboard.getPlayerTeam(PREFIX + team);
			if (playerTeam == null) {
				playerTeam = scoreboard.addPlayerTeam(PREFIX + team);
				TeamColor color = COLORS[team % COLORS.length];
				playerTeam.setColor(Optional.of(color));
				playerTeam.setDisplayName(teamName(team));
				playerTeam.setAllowFriendlyFire(false);
				playerTeam.setSeeFriendlyInvisibles(true);
			}
			scoreboard.addPlayerToTeam(name, playerTeam);
		}
	}

	public static Component teamName(int team) {
		return Component.translatable("mayhem.br.team", team + 1);
	}

	/** 배틀로얄 팀을 모두 지운다(대기실 복귀·새 게임). */
	static void clear(MinecraftServer server) {
		Scoreboard scoreboard = server.getScoreboard();
		for (PlayerTeam team : List.copyOf(scoreboard.getPlayerTeams())) {
			if (team.getName().startsWith(PREFIX)) {
				scoreboard.removePlayerTeam(team);
			}
		}
	}

	public static boolean teammates(Player a, Player b) {
		if (a == b || a.level().isClientSide()) {
			return false;
		}
		return teammates(a.getUUID(), b.getUUID(), a.level().getServer());
	}

	public static boolean teammates(UUID a, UUID b, MinecraftServer server) {
		if (server == null || a.equals(b)) {
			return false;
		}
		GameState state = GameState.get(server);
		return state.battleRoyale() && state.phase() != GamePhase.LOBBY
				&& state.battleRoyaleRun().sameTeam(a.toString(), b.toString());
	}
}
