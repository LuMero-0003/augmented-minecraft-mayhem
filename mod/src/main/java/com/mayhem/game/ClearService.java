package com.mayhem.game;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.AugmentService;
import com.mayhem.network.ClearProgressPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 야생 클리어 판정(서버 전용). 처치는 이벤트로 즉시, 보유·발전과제·증강 레벨은 1초마다 확인한다.
 * 보유 조건은 한 번 달성하면 유지된다(아이템을 써도 진행도가 내려가지 않음).
 */
public final class ClearService {
	public static final String COOP_KEY = "coop";
	private static final int CHECK_INTERVAL = 20;
	/** 플레이어별 마지막으로 보낸 진행도(바뀐 경우에만 다시 보낸다). */
	private static final Map<UUID, ClearProgressPayload> LAST_SENT = ServerMemory.map();

	private ClearService() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(ClearProgressPayload.TYPE, ClearProgressPayload.CODEC);
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			if (killer instanceof ServerPlayer player) {
				onKill(player, killed);
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(ClearService::allowDamage);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % CHECK_INTERVAL == 0) {
				checkStateConditions(server);
				syncAll(server);
			}
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> LAST_SENT.remove(handler.player.getUUID()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST_SENT.remove(handler.player.getUUID()));
	}

	public static String key(GameState state, ServerPlayer player) {
		return state.clearSettings().mode() == ClearSettings.Mode.COOP ? COOP_KEY : player.getStringUUID();
	}

	/** 지금 플레이어끼리 피해를 줄 수 있는가(진행 중이 아니면 바닐라대로 true). */
	public static boolean pvpNow(net.minecraft.server.MinecraftServer server) {
		GameState state = GameState.get(server);
		if (state.phase() != GamePhase.RUNNING) {
			return true;
		}
		return state.battleRoyale() ? BattleRoyale.pvpAllowed(state) : state.clearSettings().pvp();
	}

	/** 야생 모드 PVP 꺼짐·배틀로얄 평화 시간에는 플레이어 간 피해를 막는다(투사체는 쏜 사람 기준). */
	private static boolean allowDamage(LivingEntity target, net.minecraft.world.damagesource.DamageSource source,
			float amount) {
		if (!(target instanceof ServerPlayer victim) || !(source.getEntity() instanceof ServerPlayer attacker)
				|| attacker == victim) {
			return true;
		}
		GameState state = GameState.get(victim.level().getServer());
		if (state.phase() != GamePhase.RUNNING) {
			return true;
		}
		return state.battleRoyale() ? BattleRoyale.pvpAllowed(state) && !BrTeams.teammates(attacker, victim)
				: state.clearSettings().pvp();
	}

	static void onKill(ServerPlayer player, LivingEntity killed) {
		MinecraftServer server = player.level().getServer();
		GameState state = GameState.get(server);
		if (!isActive(state)) {
			return;
		}
		String key = key(state, player);
		List<ClearCondition> conditions = state.clearSettings().conditions();
		boolean changed = false;
		for (int i = 0; i < conditions.size(); i++) {
			ClearCondition c = conditions.get(i);
			if (c.type() == ClearCondition.Type.KILL_ENTITY
					&& BuiltInRegistries.ENTITY_TYPE.getKey(killed.getType()).equals(c.target())) {
				int current = state.clearProgress(key).get(i);
				changed |= state.setClearProgress(key, i, Math.min(c.goal(), current + 1));
			}
		}
		if (changed) {
			checkCompletion(server, key, player.getPlainTextName());
		}
	}

	private static boolean isActive(GameState state) {
		return state.phase() == GamePhase.RUNNING && !state.battleRoyale()
				&& !state.clearSettings().conditions().isEmpty();
	}

	/** 보유·발전과제·증강 레벨 조건을 확인한다. 진행도는 내려가지 않는다. */
	public static void checkStateConditions(MinecraftServer server) {
		checkStateConditions(server, server.getPlayerList().getPlayers());
	}

	/** 지정한 플레이어 목록 기준으로 확인한다(테스트의 mock 플레이어용). */
	public static void checkStateConditions(MinecraftServer server, List<ServerPlayer> players) {
		GameState state = GameState.get(server);
		if (!isActive(state)) {
			return;
		}
		if (state.clearSettings().mode() == ClearSettings.Mode.COOP) {
			if (updateStateConditions(server, state, COOP_KEY, players)) {
				checkCompletion(server, COOP_KEY, null);
			}
		} else {
			for (ServerPlayer player : players) {
				String key = player.getStringUUID();
				if (updateStateConditions(server, state, key, List.of(player))) {
					checkCompletion(server, key, player.getPlainTextName());
				}
			}
		}
	}

	private static boolean updateStateConditions(MinecraftServer server, GameState state, String key,
			List<ServerPlayer> players) {
		List<ClearCondition> conditions = state.clearSettings().conditions();
		boolean changed = false;
		for (int i = 0; i < conditions.size(); i++) {
			ClearCondition c = conditions.get(i);
			int value = switch (c.type()) {
				case KILL_ENTITY -> -1;
				case COLLECT_ITEM -> {
					Item item = BuiltInRegistries.ITEM.getValue(c.target());
					yield players.stream().mapToInt(p -> countItem(p, item)).sum();
				}
				case ADVANCEMENT -> {
					AdvancementHolder holder = server.getAdvancements().get(c.target());
					yield holder != null && players.stream()
							.anyMatch(p -> p.getAdvancements().getOrStartProgress(holder).isDone()) ? 1 : 0;
				}
				case AUGMENT_LEVEL -> players.stream().mapToInt(p -> AugmentService.data(p).level()).max().orElse(0);
			};
			if (value >= 0) {
				int current = state.clearProgress(key).get(i);
				int next = Math.max(current, Math.min(c.goal(), value));
				changed |= state.setClearProgress(key, i, next);
			}
		}
		return changed;
	}

	private static int countItem(ServerPlayer player, Item item) {
		int total = 0;
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			ItemStack stack = player.getInventory().getItem(slot);
			if (stack.is(item)) {
				total += stack.getCount();
			}
		}
		return total;
	}

	public static boolean isComplete(GameState state, String key) {
		List<ClearCondition> conditions = state.clearSettings().conditions();
		List<Integer> progress = state.clearProgress(key);
		for (int i = 0; i < conditions.size(); i++) {
			if (progress.get(i) < conditions.get(i).goal()) {
				return false;
			}
		}
		return !conditions.isEmpty();
	}

	/** @param winnerName 개인전 달성자 이름(협동이면 null) */
	static void checkCompletion(MinecraftServer server, String key, String winnerName) {
		GameState state = GameState.get(server);
		if (!isActive(state) || !isComplete(state, key)) {
			return;
		}
		if (state.clearSettings().mode() == ClearSettings.Mode.COOP) {
			finish(server, Component.translatable("mayhem.clear.coop_cleared"));
			return;
		}
		if (state.winners().contains(winnerName)) {
			return;
		}
		state.addWinner(winnerName);
		int place = state.winners().size();
		Mayhem.LOGGER.info("{} completed all clear conditions (place {})", winnerName, place);
		if (state.clearSettings().endOnFirstWinner()) {
			finish(server, Component.translatable("mayhem.clear.solo_winner", winnerName));
		} else {
			server.getPlayerList().broadcastSystemMessage(
					Component.translatable("mayhem.clear.solo_finished", winnerName, place), false);
		}
	}

	/** 게임 종료(단계 ENDED) + 방송·효과음. 배틀로얄 승리도 같은 경로. */
	static void finish(MinecraftServer server, Component message) {
		GameState.get(server).end();
		Mayhem.LOGGER.info("Game cleared: {}", message.getString());
		server.getPlayerList().broadcastSystemMessage(message, false);
		if (GameState.get(server).isPlaying()) {
			// 야생 모드 뒤풀이: 대기실로 돌아가기 전까지 증강·상점·스킬을 계속 쓴다
			server.getPlayerList().broadcastSystemMessage(
					Component.translatable("mayhem.clear.continue").withStyle(net.minecraft.ChatFormatting.GRAY), false);
		}
		GameResults.broadcast(server, message);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.level().playSound(null, player.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,
					SoundSource.MASTER, 1F, 1F);
		}
		syncAll(server);
	}

	public static ClearProgressPayload view(MinecraftServer server, ServerPlayer player) {
		GameState state = GameState.get(server);
		// 배틀로얄은 클리어 조건을 쓰지 않는다
		List<ClearCondition> conditions = state.battleRoyale() ? List.of() : state.clearSettings().conditions();
		List<Integer> progress = state.clearProgress(key(state, player));
		List<ClearProgressPayload.Entry> entries = new ArrayList<>();
		for (int i = 0; i < conditions.size(); i++) {
			ClearCondition c = conditions.get(i);
			entries.add(new ClearProgressPayload.Entry(c.describe(server), progress.get(i), c.goal()));
		}
		return new ClearProgressPayload(state.phase(), state.clearSettings().mode(), entries, state.winners());
	}

	/** 바뀐 경우에만 보낸다. 1초마다·클리어 시 호출. */
	public static void syncAll(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!ServerPlayNetworking.canSend(player, ClearProgressPayload.TYPE)) {
				continue;
			}
			ClearProgressPayload payload = view(server, player);
			if (!payload.equals(LAST_SENT.get(player.getUUID()))) {
				LAST_SENT.put(player.getUUID(), payload);
				ServerPlayNetworking.send(player, payload);
			}
		}
	}
}
