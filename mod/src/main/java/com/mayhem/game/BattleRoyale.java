package com.mayhem.game;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.network.BattleRoyaleStatePayload;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.ArrayList;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * 배틀로얄 규칙(서버 전용): 시작 분산 스폰, 오버월드 월드보더 자기장, 목숨·탈락·관전, 최후 1인 승리,
 * 평화 시간 PVP 금지, 처치·단계 경험치. 자기장은 elapsed_ticks 기준으로 진행한다.
 */
public final class BattleRoyale {
	private static final int SCATTER_ATTEMPTS = 40;
	private static final Map<UUID, BattleRoyaleStatePayload> LAST_SENT = new HashMap<>();

	private BattleRoyale() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(BattleRoyaleStatePayload.TYPE, BattleRoyaleStatePayload.CODEC);
		ServerLivingEntityEvents.AFTER_DEATH.register(BattleRoyale::afterDeath);
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			if (!alive) {
				afterRespawn(newPlayer);
			}
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			LAST_SENT.remove(handler.player.getUUID());
			onJoin(handler.player);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST_SENT.remove(handler.player.getUUID()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0) {
				announcePeaceEnd(server);
				tickBorder(server);
				syncAll(server);
			}
		});
	}

	/** 평화 시간 종료 공지를 보낸 게임 id(메모리). */
	private static int peaceAnnouncedGame = -1;

	/** 평화 시간이 끝나면 화면 가운데 제목으로 알린다(2026-12-14). 서버 재시작 등으로 한참 지난 뒤면 조용히 넘긴다. */
	static void announcePeaceEnd(MinecraftServer server) {
		GameState state = GameState.get(server);
		long peaceTicks = state.battleRoyaleSettings().peaceSeconds() * 20L;
		if (!isRunning(state) || peaceTicks <= 0 || !pvpAllowed(state) || peaceAnnouncedGame == state.gameId()) {
			return;
		}
		peaceAnnouncedGame = state.gameId();
		if (state.elapsedTicks() - peaceTicks > 100) {
			return;
		}
		server.getPlayerList().broadcastSystemMessage(Component.translatable("mayhem.br.peace_over.chat"), false);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(10, 60, 20));
			player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(
					Component.translatable("mayhem.br.peace_over.subtitle")));
			player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(
					Component.translatable("mayhem.br.peace_over.title")));
			player.level().playSound(null, player.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.MASTER, 0.8F, 1F);
		}
	}

	public static boolean isRunning(GameState state) {
		return state.battleRoyale() && state.phase() == GamePhase.RUNNING;
	}

	/** 평화 시간이 지났는지(배틀로얄 PVP 허용 여부). */
	public static boolean pvpAllowed(GameState state) {
		return state.elapsedTicks() >= state.battleRoyaleSettings().peaceSeconds() * 20L;
	}

	/** 포탈 이동을 막는지(믹스인에서 호출). */
	public static boolean blocksDimensionTravel(MinecraftServer server) {
		GameState state = GameState.get(server);
		return isRunning(state) && state.battleRoyaleSettings().blockDimensions();
	}

	/** 게임 시작 직후(state.start 뒤) 호출. 참가자 = 현재 접속자 전원. */
	public static void onStart(MinecraftServer server) {
		onStart(server, server.getPlayerList().getPlayers());
	}

	public static void onStart(MinecraftServer server, List<ServerPlayer> players) {
		onStart(server, players, true);
	}

	/**
	 * @param scatter 참가자를 자기장 안으로 분산 이동할지. 테스트는 false로 호출한다
	 *                (먼 청크를 동기 로드하는 동안 다른 테스트가 끼어 실행되는 것을 막기 위해).
	 */
	static void onStart(MinecraftServer server, List<ServerPlayer> players, boolean scatter) {
		GameState state = GameState.get(server);
		BattleRoyaleSettings settings = state.battleRoyaleSettings();
		ServerLevel level = server.overworld();
		WorldBorder border = level.getWorldBorder();
		BattleRoyaleRun.BorderBackup backup = state.battleRoyaleRun().backup().orElseGet(() ->
				new BattleRoyaleRun.BorderBackup(border.getSize(), border.getCenterX(), border.getCenterZ(),
						border.getDamagePerBlock()));

		RandomSource random = level.getRandom();
		BlockPos spawn = level.getRespawnData().pos();
		double offset = (settings.borderStart() - settings.borderEnd()) / 4.0;
		double centerX = spawn.getX() + 0.5 + (random.nextDouble() * 2 - 1) * offset;
		double centerZ = spawn.getZ() + 0.5 + (random.nextDouble() * 2 - 1) * offset;
		border.setCenter(centerX, centerZ);
		border.setSize(settings.borderStart());
		border.setDamagePerBlock(settings.damagePerBlock());

		Map<String, Integer> lives = new HashMap<>();
		Map<String, String> names = new HashMap<>();
		for (ServerPlayer player : players) {
			lives.put(player.getStringUUID(), settings.lives());
			names.put(player.getStringUUID(), player.getPlainTextName());
		}
		state.setBattleRoyaleRun(new BattleRoyaleRun(lives, names, 0, centerX, centerZ, Optional.of(backup)));

		double minDistance = Math.min(64, settings.borderStart() / (2.0 * Math.sqrt(Math.max(1, players.size()))));
		List<BlockPos> used = new ArrayList<>();
		for (ServerPlayer player : players) {
			player.setGameMode(GameType.SURVIVAL);
			player.setHealth(player.getMaxHealth());
			if (!scatter) {
				continue;
			}
			BlockPos pos = randomSurface(level, centerX, centerZ, settings.borderStart() / 2.0 - 16, used, minDistance);
			used.add(pos);
			teleport(player, level, pos);
		}
		Mayhem.LOGGER.info("Battle royale started: {} players, border {} -> {} at ({}, {})", players.size(),
				settings.borderStart(), settings.borderEnd(), Math.round(centerX), Math.round(centerZ));
		syncAll(server);
	}

	/** 대기실 복귀 시 월드보더 복원, 탈락자 관전 해제. */
	public static void onReset(MinecraftServer server) {
		GameState state = GameState.get(server);
		BattleRoyaleRun run = state.battleRoyaleRun();
		run.backup().ifPresent(backup -> {
			WorldBorder border = server.overworld().getWorldBorder();
			border.setCenter(backup.centerX(), backup.centerZ());
			border.setSize(backup.size());
			border.setDamagePerBlock(backup.damagePerBlock());
		});
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (run.participant(player.getStringUUID()) && player.gameMode() == GameType.SPECTATOR) {
				player.setGameMode(GameType.SURVIVAL);
			}
		}
		state.setBattleRoyaleRun(BattleRoyaleRun.EMPTY);
		syncAll(server);
	}

	public enum SkipResult { OK, NOT_RUNNING, NO_MORE }

	/** G4 디버그: 다음 자기장 축소가 바로 시작되게 진행 시간을 당긴다(위협도도 같이 오른다). */
	public static SkipResult skipToNextShrink(MinecraftServer server) {
		GameState state = GameState.get(server);
		if (!isRunning(state)) {
			return SkipResult.NOT_RUNNING;
		}
		BattleRoyaleSettings settings = state.battleRoyaleSettings();
		int next = state.battleRoyaleRun().shrinksStarted();
		if (next >= settings.phases()) {
			return SkipResult.NO_MORE;
		}
		long at = settings.shrinkStartTicks(next);
		state.setElapsedTicks(Math.max(state.elapsedTicks(), at));
		tickBorder(server);
		return SkipResult.OK;
	}

	/** G4 디버그: 평화 시간을 바로 끝낸다. */
	public static SkipResult endPeace(MinecraftServer server) {
		GameState state = GameState.get(server);
		if (!isRunning(state)) {
			return SkipResult.NOT_RUNNING;
		}
		state.setElapsedTicks(Math.max(state.elapsedTicks(), state.battleRoyaleSettings().peaceSeconds() * 20L));
		syncAll(server);
		return SkipResult.OK;
	}

	static void tickBorder(MinecraftServer server) {
		GameState state = GameState.get(server);
		if (!isRunning(state)) {
			return;
		}
		BattleRoyaleSettings settings = state.battleRoyaleSettings();
		BattleRoyaleRun run = state.battleRoyaleRun();
		int next = run.shrinksStarted();
		if (next >= settings.phases() || state.elapsedTicks() < settings.shrinkStartTicks(next)) {
			return;
		}
		ServerLevel level = server.overworld();
		WorldBorder border = level.getWorldBorder();
		double from = next == 0 ? settings.borderStart() : settings.sizeAfter(next - 1);
		border.lerpSizeBetween(from, settings.sizeAfter(next), settings.shrinkSeconds() * 20L, level.getGameTime());
		border.setDamagePerBlock(settings.damagePerBlock() * (next + 1));
		state.setBattleRoyaleRun(run.withShrinksStarted(next + 1));
		Mayhem.LOGGER.info("Battle royale border shrink {}/{}: {} -> {}", next + 1, settings.phases(), from,
				settings.sizeAfter(next));
		server.getPlayerList().broadcastSystemMessage(Component.translatable("mayhem.br.shrink", next + 1,
				settings.phases(), (int) settings.sizeAfter(next)), false);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (run.livesOf(player.getStringUUID()) > 0) {
				AugmentService.earnXp(player, settings.phaseXp());
				// 탐험가 9단계(배틀로얄): scaled_attribute source shrink가 이 시각부터 seconds초 켜진다
				com.mayhem.augment.BuffTimers.mark(player, "shrink");
				// 보급 투하(2026-12-14)
				BrPerks.supplyDrop(player);
				player.level().playSound(null, player.blockPosition(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.MASTER,
						0.6F, 1.2F);
			}
		}
	}

	private static void afterDeath(LivingEntity entity, DamageSource source) {
		if (!(entity instanceof ServerPlayer victim)) {
			return;
		}
		MinecraftServer server = victim.level().getServer();
		GameState state = GameState.get(server);
		BattleRoyaleRun run = state.battleRoyaleRun();
		String uuid = victim.getStringUUID();
		if (!isRunning(state) || run.livesOf(uuid) <= 0) {
			return;
		}
		if (com.mayhem.pet.TamerBonus.creditedPlayer(victim.level().getServer(), source.getEntity()) instanceof ServerPlayer killer
				&& killer != victim) {
			AugmentService.earnXp(killer, state.battleRoyaleSettings().killXp());
		}
		int left = run.livesOf(uuid) - 1;
		run = run.withLives(uuid, left);
		state.setBattleRoyaleRun(run);
		if (left > 0) {
			victim.sendSystemMessage(Component.translatable("mayhem.br.lives_left", left));
			return;
		}
		Mayhem.LOGGER.info("{} eliminated, {} alive", victim.getPlainTextName(), run.aliveCount());
		server.getPlayerList().broadcastSystemMessage(Component.translatable("mayhem.br.eliminated",
				victim.getPlainTextName(), run.aliveCount()), false);
		checkWinner(server);
	}

	/** 생존자가 1명 이하면 게임 종료. */
	static void checkWinner(MinecraftServer server) {
		GameState state = GameState.get(server);
		BattleRoyaleRun run = state.battleRoyaleRun();
		if (!isRunning(state) || run.aliveCount() > 1) {
			return;
		}
		Optional<String> winner = run.lives().entrySet().stream().filter(e -> e.getValue() > 0)
				.map(e -> run.names().getOrDefault(e.getKey(), e.getKey())).findFirst();
		winner.ifPresent(state::addWinner);
		ClearService.finish(server, winner.map(name -> Component.translatable("mayhem.br.winner", name))
				.orElse(Component.translatable("mayhem.br.no_winner")));
	}

	private static void afterRespawn(ServerPlayer player) {
		GameState state = GameState.get(player.level().getServer());
		BattleRoyaleRun run = state.battleRoyaleRun();
		if (!state.battleRoyale() || state.phase() == GamePhase.LOBBY || !run.participant(player.getStringUUID())) {
			return;
		}
		if (run.livesOf(player.getStringUUID()) <= 0) {
			player.setGameMode(GameType.SPECTATOR);
			return;
		}
		if (state.phase() == GamePhase.RUNNING) {
			respawnInsideBorder(player, state.battleRoyaleSettings());
		}
	}

	/** 현재 자기장 안 무작위 지표면으로 이동 + 잠깐 무적(저항 5). */
	public static void respawnInsideBorder(ServerPlayer player, BattleRoyaleSettings settings) {
		ServerLevel level = player.level().getServer().overworld();
		WorldBorder border = level.getWorldBorder();
		BlockPos pos = randomSurface(level, border.getCenterX(), border.getCenterZ(), border.getSize() / 2.0 - 4, List.of(), 0);
		teleport(player, level, pos);
		if (settings.respawnInvulnSeconds() > 0) {
			player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, settings.respawnInvulnSeconds() * 20, 4));
		}
	}

	private static void onJoin(ServerPlayer player) {
		GameState state = GameState.get(player.level().getServer());
		if (isRunning(state) && player.gameMode() != GameType.SPECTATOR
				&& state.battleRoyaleRun().livesOf(player.getStringUUID()) <= 0) {
			// 늦게 들어온 사람·탈락자는 관전
			player.setGameMode(GameType.SPECTATOR);
		}
	}

	static BlockPos randomSurface(ServerLevel level, double centerX, double centerZ, double radius,
			List<BlockPos> others, double minDistance) {
		RandomSource random = level.getRandom();
		double r = Math.max(1, radius);
		BlockPos fallback = null;
		for (int attempt = 0; attempt < SCATTER_ATTEMPTS; attempt++) {
			int x = (int) Math.floor(centerX + (random.nextDouble() * 2 - 1) * r);
			int z = (int) Math.floor(centerZ + (random.nextDouble() * 2 - 1) * r);
			// getHeight는 로드되지 않은 청크에서 월드 최저 높이를 돌려준다(야생 월드에서 전원이 바닥 아래로 떨어지던 원인).
			// 청크를 먼저 불러온다(없으면 생성).
			level.getChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (y <= level.getMinY()) {
				continue; // 디딜 블록이 없는 기둥(공허)
			}
			BlockPos pos = new BlockPos(x, y, z);
			if (fallback == null) {
				fallback = pos;
			}
			boolean dry = level.getFluidState(pos.below()).isEmpty() && level.getFluidState(pos).isEmpty();
			boolean spaced = others.stream().allMatch(o -> o.distSqr(pos) >= minDistance * minDistance);
			if (dry && spaced) {
				return pos;
			}
		}
		if (fallback == null) {
			// 끝까지 디딜 곳이 없으면 월드 스폰(바닐라가 안전한 위치를 정해 둔 곳)
			BlockPos spawn = level.getRespawnData().pos();
			level.getChunk(SectionPos.blockToSectionCoord(spawn.getX()), SectionPos.blockToSectionCoord(spawn.getZ()));
			fallback = new BlockPos(spawn.getX(), Math.max(spawn.getY(),
					level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn.getX(), spawn.getZ())), spawn.getZ());
		}
		return fallback;
	}

	private static void teleport(ServerPlayer player, ServerLevel level, BlockPos pos) {
		player.teleportTo(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, Set.of(), player.getYRot(),
				player.getXRot(), true);
		player.fallDistance = 0;
	}

	public static BattleRoyaleStatePayload view(MinecraftServer server, ServerPlayer player) {
		GameState state = GameState.get(server);
		if (!state.battleRoyale() || state.phase() == GamePhase.LOBBY) {
			return BattleRoyaleStatePayload.INACTIVE;
		}
		BattleRoyaleSettings settings = state.battleRoyaleSettings();
		BattleRoyaleRun run = state.battleRoyaleRun();
		long elapsed = state.elapsedTicks();
		int started = run.shrinksStarted();
		long shrinkTicks = settings.shrinkSeconds() * 20L;
		long lastStart = started > 0 ? settings.shrinkStartTicks(started - 1) : 0;
		boolean shrinking = started > 0 && elapsed < lastStart + shrinkTicks;
		long nextEvent;
		int stage;
		if (shrinking) {
			stage = started;
			nextEvent = lastStart + shrinkTicks;
		} else {
			stage = started + 1;
			nextEvent = started < settings.phases() ? settings.shrinkStartTicks(started) : elapsed;
		}
		int seconds = (int) Math.max(0, (nextEvent - elapsed + 19) / 20);
		int peace = (int) Math.max(0, (settings.peaceSeconds() * 20L - elapsed + 19) / 20);
		return new BattleRoyaleStatePayload(true, run.livesOf(player.getStringUUID()), (int) run.aliveCount(), stage,
				settings.phases(), shrinking, seconds, peace, (int) server.overworld().getWorldBorder().getSize(),
				state.phase() == GamePhase.ENDED);
	}

	public static void syncAll(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!ServerPlayNetworking.canSend(player, BattleRoyaleStatePayload.TYPE)) {
				continue;
			}
			BattleRoyaleStatePayload payload = view(server, player);
			if (!payload.equals(LAST_SENT.get(player.getUUID()))) {
				LAST_SENT.put(player.getUUID(), payload);
				ServerPlayNetworking.send(player, payload);
			}
		}
	}
}
