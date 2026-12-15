package com.mayhem.game;

import com.mayhem.ServerMemory;
import com.mayhem.augment.AugmentService;
import com.mayhem.combat.DamageCredit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * 배틀로얄 보상·공지(2026-12-14, 수치는 {@link BrFragments}).
 * <ul>
 * <li>처치: 조각 + 상대 조각 일부 + 선택권, 어시스트(10초 안에 피해를 준 다른 플레이어) 조각, 킬 피드.</li>
 * <li>일정 시간마다·축소마다 생존자 조각, 전리품 상자 첫 개봉·적대 몹 처치 확률 조각.</li>
 * <li>공용 보급: 축소마다 다음 자기장 안에 보급 상자, 처음 연 사람에게 조각(뒤 단계일수록 좋은 전리품).</li>
 * </ul>
 */
public final class BrRewards {
	public static final int ASSIST_TICKS = 200;
	public static final ResourceKey<LootTable> SUPPLY_LOOT = ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,
			Identifier.fromNamespaceAndPath("mayhem", "chests/br_supply"));
	public static final ResourceKey<LootTable> SUPPLY_LOOT_LATE = ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,
			Identifier.fromNamespaceAndPath("mayhem", "chests/br_supply_late"));

	/** 대상 UUID → (공격자 UUID → 마지막 피해 tick) */
	private static final Map<UUID, Map<UUID, Long>> DAMAGERS = ServerMemory.map();
	/** 공용 보급 상자 위치(이번 게임, 아직 열리지 않은 것) */
	private static final List<BlockPos> SUPPLIES = ServerMemory.list();
	private static int supplyGame = -1;
	/** 떠돌이의 감: 다음 축소 보급 위치를 미리 정해 둔다(게임 id, 축소 번호, 위치) */
	private static int hintGame = -1;
	private static int hintShrink = -1;
	private static BlockPos hintPos;
	public static final int SUPPLY_HINT_TICKS = 600;

	private BrRewards() {
	}

	public static void register() {
		DamageCredit.DEALT.register(hit -> {
			if (hit.target() instanceof ServerPlayer victim && hit.attacker() != victim) {
				DAMAGERS.computeIfAbsent(victim.getUUID(), k -> new HashMap<>())
						.put(hit.attacker().getUUID(), (long) victim.level().getServer().getTickCount());
			}
		});
	}

	private static boolean running(MinecraftServer server) {
		return BattleRoyale.isRunning(GameState.get(server));
	}

	private static BrFragments rules(MinecraftServer server) {
		return GameState.get(server).battleRoyaleSettings().fragments();
	}

	/** 플레이어 사망(목숨 차감 전): 처치 보상·어시스트·킬 피드. killer는 없을 수 있다. */
	static void onPlayerKilled(MinecraftServer server, ServerPlayer victim, ServerPlayer killer, int livesLeft) {
		BrFragments rules = rules(server);
		Map<UUID, Long> damagers = DAMAGERS.remove(victim.getUUID());
		if (killer != null && killer != victim) {
			// 암시장 상인: 빼앗는 비율 +(정수 %로 계산: 0.30 + 0.15가 0.4499…가 되어 1개 덜 빼앗던 문제)
			int stealPercent = Math.min(100, rules.stealPercent() + (int) Math.round(
					com.mayhem.augment.ModAttributes.value(killer, com.mayhem.augment.ModAttributes.BR_STEAL_BONUS) * 100));
			int stolen = AugmentService.data(victim).fragments() * stealPercent / 100;
			if (stolen > 0 && AugmentService.spendFragments(victim, stolen)) {
				victim.sendSystemMessage(Component.translatable("mayhem.br.fragments_stolen", stolen, killer.getDisplayName()));
			} else {
				stolen = 0;
			}
			// 사냥꾼 4단계(배틀로얄): 처치 조각 +
			int gain = rules.kill() + stolen
					+ (int) com.mayhem.augment.ModAttributes.value(killer, com.mayhem.augment.ModAttributes.BR_KILL_FRAGMENTS);
			if (gain > 0) {
				AugmentService.addFragments(killer, gain);
			}
			if (rules.killToken()) {
				AugmentService.grantTokens(killer, 1);
			}
			killer.sendSystemMessage(Component.translatable("mayhem.br.kill_reward", gain, rules.killToken() ? 1 : 0)
					.withStyle(ChatFormatting.GOLD), true);
		}
		long now = server.getTickCount();
		if (damagers != null && rules.assist() > 0) {
			for (Map.Entry<UUID, Long> e : damagers.entrySet()) {
				if (now - e.getValue() > ASSIST_TICKS || killer != null && e.getKey().equals(killer.getUUID())) {
					continue;
				}
				ServerPlayer helper = server.getPlayerList().getPlayer(e.getKey());
				if (helper != null && helper != victim) {
					AugmentService.addFragments(helper, rules.assist());
					helper.sendSystemMessage(Component.translatable("mayhem.br.assist_reward", rules.assist(),
							victim.getDisplayName()), true);
				}
			}
		}
		killFeed(server, victim, killer, livesLeft);
	}

	private static void killFeed(MinecraftServer server, ServerPlayer victim, ServerPlayer killer, int livesLeft) {
		BattleRoyaleRun run = GameState.get(server).battleRoyaleRun();
		Component remaining = run.teamGame()
				? Component.translatable("mayhem.br.feed.teams_left", run.aliveTeams())
				: Component.translatable("mayhem.br.feed.players_left", run.aliveCount());
		Component line = killer != null && killer != victim
				? Component.translatable("mayhem.br.feed.kill", killer.getDisplayName(), victim.getDisplayName())
				: Component.translatable("mayhem.br.feed.death", victim.getDisplayName());
		Component status = livesLeft > 0 ? Component.translatable("mayhem.br.feed.lives", livesLeft)
				: Component.translatable("mayhem.br.feed.out");
		server.getPlayerList().broadcastSystemMessage(Component.empty().append(line).append(" ").append(status)
				.append(" ").append(remaining).withStyle(ChatFormatting.GRAY), false);
	}

	/** 1초마다: 보급 위치 미리 알림, 주기 조각. */
	static void tickSecond(MinecraftServer server) {
		GameState state = GameState.get(server);
		if (!BattleRoyale.isRunning(state)) {
			return;
		}
		hintNextSupply(server, state);
		BrFragments rules = state.battleRoyaleSettings().fragments();
		long interval = rules.intervalSeconds() * 20L;
		long elapsed = state.elapsedTicks();
		if (interval <= 0 || rules.intervalAmount() <= 0 || elapsed < interval || elapsed % interval >= 20) {
			return;
		}
		for (ServerPlayer player : aliveParticipants(server)) {
			AugmentService.addFragments(player, rules.intervalAmount());
			player.sendSystemMessage(Component.translatable("mayhem.br.interval_reward", rules.intervalAmount()), true);
		}
	}

	/** 다음 축소 30초 전: 보급 위치를 미리 정하고, 떠돌이의 감이 있고 혼자인 생존자에게만 알린다. */
	private static void hintNextSupply(MinecraftServer server, GameState state) {
		BattleRoyaleSettings settings = state.battleRoyaleSettings();
		int next = state.battleRoyaleRun().shrinksStarted();
		if (next >= settings.phases() || hintGame == state.gameId() && hintShrink == next) {
			return;
		}
		long left = settings.shrinkStartTicks(next) - state.elapsedTicks();
		if (left > SUPPLY_HINT_TICKS || left <= 0) {
			return;
		}
		List<ServerPlayer> hinted = aliveParticipants(server).stream()
				.filter(p -> com.mayhem.augment.ModAttributes.value(p, com.mayhem.augment.ModAttributes.BR_SUPPLY_HINT) > 0
						&& com.mayhem.augment.Conditions.solo(p))
				.toList();
		if (hinted.isEmpty()) {
			return;
		}
		hintGame = state.gameId();
		hintShrink = next;
		hintPos = supplySpot(server, settings.sizeAfter(next));
		for (ServerPlayer player : hinted) {
			player.sendSystemMessage(Component.translatable("mayhem.br.supply_hint", (int) ((left + 19) / 20), hintPos.getX(),
					hintPos.getY(), hintPos.getZ()).withStyle(ChatFormatting.AQUA));
		}
	}

	private static BlockPos supplySpot(MinecraftServer server, double nextSize) {
		ServerLevel level = server.overworld();
		var border = level.getWorldBorder();
		BlockPos pos = BattleRoyale.randomSurface(level, border.getCenterX(), border.getCenterZ(),
				Math.max(4, nextSize / 2.0 - 8), List.of(), 0);
		return level.getBlockState(pos).canBeReplaced() ? pos : pos.above();
	}

	static List<ServerPlayer> aliveParticipants(MinecraftServer server) {
		BattleRoyaleRun run = GameState.get(server).battleRoyaleRun();
		return server.getPlayerList().getPlayers().stream()
				.filter(p -> run.livesOf(p.getStringUUID()) > 0 && p.gameMode() != GameType.SPECTATOR).toList();
	}

	/** 축소가 시작될 때: 생존자 조각 + 다음 자기장 안 공용 보급. */
	static void onShrink(MinecraftServer server, int shrinkIndex, double nextSize) {
		BrFragments rules = rules(server);
		for (ServerPlayer player : aliveParticipants(server)) {
			if (rules.phase() > 0) {
				AugmentService.addFragments(player, rules.phase());
			}
			com.mayhem.combat.Guards.onShrink(player);
			// 전투 식량: 축소마다 황금 당근
			int food = (int) com.mayhem.augment.ModAttributes.value(player, com.mayhem.augment.ModAttributes.BR_SHRINK_FOOD);
			if (food > 0) {
				com.mayhem.augment.ItemGrants.give(player, new net.minecraft.world.item.ItemStack(
						net.minecraft.world.item.Items.GOLDEN_CARROT, food));
			}
		}
		GameState state = GameState.get(server);
		ServerLevel level = server.overworld();
		BlockPos pos = hintGame == state.gameId() && hintShrink == shrinkIndex && hintPos != null ? hintPos
				: supplySpot(server, nextSize);
		level.setBlock(pos, Blocks.BARREL.defaultBlockState(), 3);
		boolean late = shrinkIndex + 1 >= Math.max(2, (state.battleRoyaleSettings().phases() + 1) / 2 + 1);
		if (level.getBlockEntity(pos) instanceof RandomizableContainer container) {
			container.setLootTable(late ? SUPPLY_LOOT_LATE : SUPPLY_LOOT, level.getRandom().nextLong());
		}
		addSupply(server, pos);
		level.playSound(null, pos, com.mayhem.skill.ModSounds.SKILL_SUPPLY_DROP, SoundSource.MASTER, 4F, 1F);
		server.getPlayerList().broadcastSystemMessage(Component.translatable("mayhem.br.public_supply", pos.getX(),
				pos.getY(), pos.getZ()).withStyle(ChatFormatting.AQUA), false);
	}

	static void addSupply(MinecraftServer server, BlockPos pos) {
		int gameId = GameState.get(server).gameId();
		if (supplyGame != gameId) {
			supplyGame = gameId;
			SUPPLIES.clear();
		}
		SUPPLIES.add(pos.immutable());
	}

	/** 지금 남은 공용 보급 위치(미니맵 표시용). */
	public static List<BlockPos> supplies(MinecraftServer server) {
		return supplyGame == GameState.get(server).gameId() ? List.copyOf(SUPPLIES) : List.of();
	}

	/** 전리품 컨테이너가 처음 열렸을 때(LootTableFillMixin): 공용 보급·상자 확률 조각. */
	public static void onLootOpened(ServerPlayer player, Container container) {
		MinecraftServer server = player.level().getServer();
		if (!running(server)) {
			return;
		}
		BrFragments rules = rules(server);
		if (container instanceof BlockEntity be && SUPPLIES.remove(be.getBlockPos())) {
			// 떠돌이의 감: 보급 첫 개봉 조각 +
			int supply = rules.supply()
					+ (int) com.mayhem.augment.ModAttributes.value(player, com.mayhem.augment.ModAttributes.BR_SUPPLY_HINT);
			if (supply > 0) {
				AugmentService.addFragments(player, supply);
			}
			com.mayhem.augment.ModAdvancements.award(player, com.mayhem.augment.ModAdvancements.FIRST_SUPPLY);
			server.getPlayerList().broadcastSystemMessage(Component.translatable("mayhem.br.supply_opened",
					player.getDisplayName(), supply).withStyle(ChatFormatting.AQUA), false);
			return;
		}
		if (rules.chestPercent() > 0 && player.getRandom().nextInt(100) < rules.chestPercent()) {
			AugmentService.addFragments(player, 1);
			player.sendSystemMessage(Component.translatable("mayhem.br.chest_fragment"), true);
		}
	}

	/** 적대 몹 처치 확률 조각. */
	public static void onMobKilled(ServerPlayer player, LivingEntity killed) {
		MinecraftServer server = player.level().getServer();
		if (!(killed instanceof Enemy) || !running(server)) {
			return;
		}
		int percent = rules(server).mobPercent();
		if (percent > 0 && player.getRandom().nextInt(100) < percent) {
			AugmentService.addFragments(player, 1);
			player.sendSystemMessage(Component.translatable("mayhem.br.mob_fragment"), true);
		}
	}

	static void reset() {
		DAMAGERS.clear();
		SUPPLIES.clear();
		hintGame = -1;
		hintShrink = -1;
		hintPos = null;
	}
}
