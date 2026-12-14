package com.mayhem.monster;

import com.mayhem.augment.AugmentTier;
import com.mayhem.game.GameState;
import com.mayhem.network.MonsterDraftPayload;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;

/**
 * 몬스터 진영 뽑기(서버 전용). 접속자 평균 보유 증강 수가 기준(3, 5, 8, 12, 17…)을 넘거나 오래 뽑지 않았으면
 * 한 라운드: 그룹마다 카드 3장 중 1장을 서버가 고른다. 목록이 바닥난 그룹은 단련 1중첩.
 */
public final class MonsterDraft {
	public static final int CARDS = 3;

	private MonsterDraft() {
	}

	public record Result(Identifier group, List<Identifier> cards, List<AugmentTier> tiers, int chosen, boolean forge,
			int forgeLevel) {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(MonsterDraftPayload.TYPE, MonsterDraftPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0) {
				checkChanges(server);
				tryDraw(server);
			}
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(server -> lastSignature = Long.MIN_VALUE);
	}

	private static long lastSignature = Long.MIN_VALUE;

	/**
	 * 진영이 켜지고 꺼지거나(새 게임·대기실·배틀로얄·규칙·난이도) 진영 상태·규칙이 바뀌면 로드된 몹을 다시 맞춘다.
	 * 모디파이어는 영구라 그냥 두면 청크를 다시 불러올 때까지 지난 상태가 남는다.
	 */
	public static void checkChanges(MinecraftServer server) {
		boolean active = active(server);
		long signature = java.util.Objects.hash(active, GameState.get(server).monsterRules(),
				active ? MonsterFaction.get(server).version() : 0);
		if (signature != lastSignature) {
			lastSignature = signature;
			MonsterFactionApply.syncLoaded(server);
		}
	}

	/** 다음 라운드까지 남은 진행 tick: 기준을 넘었으면 최소 간격, 아니면 바닥값(최소 간격 이상)까지. */
	public static long ticksToNext(MonsterRules rules, double averageOwned, int nextThreshold, long elapsed, long lastRoundTick) {
		long wait = averageOwned >= nextThreshold ? rules.minIntervalTicks()
				: Math.max(rules.minIntervalTicks(), rules.floorTicks());
		return Math.max(0, lastRoundTick + wait - elapsed);
	}

	public static boolean due(MonsterRules rules, double averageOwned, int nextThreshold, long elapsed, long lastRoundTick) {
		long since = elapsed - lastRoundTick;
		return since >= rules.minIntervalTicks() && (averageOwned >= nextThreshold || since >= rules.floorTicks());
	}

	/** 진영 뽑기가 켜지는 상황: 야생 진행 중·규칙 켜짐·평화로움 아님. */
	public static boolean active(MinecraftServer server) {
		return GameState.get(server).isPlaying() && visible(server);
	}

	/** 진영 현황을 보여 줄 상황: 야생 모드·몬스터 강화 켜짐·평화로움 아님(대기실 포함). */
	public static boolean visible(MinecraftServer server) {
		GameState state = GameState.get(server);
		return !state.battleRoyale() && state.monsterRules().enabled()
				&& server.overworld().getDifficulty() != Difficulty.PEACEFUL;
	}

	/** 접속자가 있고 진영 뽑기가 켜져 있을 때 기준을 넘었으면 1라운드. */
	public static void tryDraw(MinecraftServer server) {
		if (!active(server) || server.getPlayerList().getPlayers().stream().allMatch(ServerPlayer::isSpectator)) {
			return;
		}
		GameState state = GameState.get(server);
		MonsterFaction faction = MonsterFaction.get(server);
		if (due(state.monsterRules(), MonsterAugments.averageOwned(server), faction.nextThreshold(), state.elapsedTicks(),
				faction.lastRoundTick())) {
			drawRound(server);
		}
	}

	/** 관리자: 기준과 상관없이 지금 1라운드. 진영 뽑기가 꺼진 상황이면 false. */
	public static boolean forceRound(MinecraftServer server) {
		if (!active(server)) {
			return false;
		}
		drawRound(server);
		return true;
	}

	/** 관리자: 이번 게임의 진영 상태를 비우고 몹에서도 뗀다. */
	public static void resetFaction(MinecraftServer server) {
		GameState state = GameState.get(server);
		MonsterFaction.get(server).resetFor(state.gameId(), state.monsterRules().firstThreshold());
		MonsterFactionApply.syncLoaded(server);
	}

	/** 그룹마다 1장(또는 단련)을 정하고 라운드를 기록·공지한다. */
	public static List<Result> drawRound(MinecraftServer server) {
		GameState state = GameState.get(server);
		MonsterFaction faction = MonsterFaction.get(server);
		RandomSource random = server.overworld().getRandom();
		AugmentTier tier = MonsterRules.roundTier(faction.rounds() + 1, random);
		List<Result> results = new ArrayList<>();
		for (Identifier group : MonsterGroup.ordered(server)) {
			List<Holder.Reference<MonsterAugmentDefinition>> pool = candidates(server, faction, group, tier);
			if (pool.isEmpty()) {
				faction.addForge(group);
				results.add(new Result(group, List.of(), List.of(), 0, true, faction.forge(group)));
				continue;
			}
			List<Holder.Reference<MonsterAugmentDefinition>> cards = pickWeighted(pool, CARDS, random);
			int chosen = random.nextInt(cards.size());
			faction.addOwned(group, cards.get(chosen).key().identifier());
			results.add(new Result(group, cards.stream().map(h -> h.key().identifier()).toList(),
					cards.stream().map(h -> h.value().tier()).toList(), chosen, false, 0));
		}
		faction.recordRound(state.elapsedTicks(), state.monsterRules().thresholdAfter(faction.nextThreshold(), faction.rounds()));
		MonsterFactionApply.syncLoaded(server);
		announce(server, results);
		return results;
	}

	/** 미획득·미봉인 중 라운드 등급이 맞는 것, 없으면 등급 무관. */
	public static List<Holder.Reference<MonsterAugmentDefinition>> candidates(MinecraftServer server, MonsterFaction faction,
			Identifier group, AugmentTier tier) {
		List<Holder.Reference<MonsterAugmentDefinition>> open = MonsterAugments.lookup(server).listElements()
				.filter(h -> h.value().group().equals(group) && !faction.owns(group, h.key().identifier())
						&& !faction.sealed(group).contains(h.key().identifier()))
				.sorted(java.util.Comparator.comparing(h -> h.key().identifier().toString())).toList();
		List<Holder.Reference<MonsterAugmentDefinition>> matching = open.stream().filter(h -> h.value().tier() == tier).toList();
		return matching.isEmpty() ? open : matching;
	}

	/** 가중치로 서로 다른 것을 최대 count개. */
	public static <T extends Holder.Reference<MonsterAugmentDefinition>> List<T> pickWeighted(List<T> pool, int count,
			RandomSource random) {
		List<T> left = new ArrayList<>(pool);
		List<T> picked = new ArrayList<>();
		while (picked.size() < count && !left.isEmpty()) {
			int total = left.stream().mapToInt(h -> h.value().weight()).sum();
			int r = random.nextInt(total);
			for (int i = 0; i < left.size(); i++) {
				r -= left.get(i).value().weight();
				if (r < 0) {
					picked.add(left.remove(i));
					break;
				}
			}
		}
		return picked;
	}

	private static void announce(MinecraftServer server, List<Result> results) {
		for (Result result : results) {
			Component group = groupName(result.group()).withStyle(ChatFormatting.RED);
			Component message = result.forge()
					? Component.translatable("mayhem.monster.draft.forge", group,
							Component.translatable("mayhem.monster.forge", result.forgeLevel()).withStyle(ChatFormatting.GRAY))
					: Component.translatable("mayhem.monster.draft.announce", group,
							augmentName(result.cards().get(result.chosen())).withStyle(color(result.tiers().get(result.chosen()))));
			server.getPlayerList().broadcastSystemMessage(message, false);
			MonsterDraftPayload payload = new MonsterDraftPayload(result.group(), result.cards(), result.tiers(),
					result.chosen(), result.forge(), result.forgeLevel());
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (ServerPlayNetworking.canSend(player, MonsterDraftPayload.TYPE)) {
					ServerPlayNetworking.send(player, payload);
				}
			}
		}
	}

	public static MutableComponent groupName(Identifier group) {
		return Component.translatable("monster_group." + group.getNamespace() + "." + group.getPath());
	}

	public static MutableComponent augmentName(Identifier augment) {
		return Component.literal("[").append(Component.translatable(
				"monster_augment." + augment.getNamespace() + "." + augment.getPath())).append("]");
	}

	public static ChatFormatting color(AugmentTier tier) {
		return switch (tier) {
			case GOLD -> ChatFormatting.GOLD;
			case DIAMOND -> ChatFormatting.AQUA;
			default -> ChatFormatting.GRAY;
		};
	}
}
