package com.mayhem.game;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

/**
 * 배틀로얄 부활·접속 끊김(2026-12-14, 서버 메모리).
 * <ul>
 * <li>부활 대기: 목숨이 남은 참가자는 부활하면 대기 시간 동안 관전(죽은 자리) 뒤 자기장 안 무작위 위치로.</li>
 * <li>인벤토리 유지: 배틀로얄 참가자는 죽어도 인벤토리를 잃지 않는다({@code MiscPassives.stashOnDeath}).</li>
 * <li>사망 화면에서 {@link #FORCE_RESPAWN_TICKS} 동안 부활하지 않으면 자동으로 부활시킨다(판이 끝나지 않는 것 방지).</li>
 * <li>접속 끊김: 진행 중 나간 생존자는 설정 시간 뒤 탈락하고 나간 자리 상자에 인벤토리가 남는다. 다시 들어오면 비운다.
 * 서버가 다시 켜져 기록이 없는 사람도 같은 시간 뒤 탈락한다(인벤토리는 그대로 둔다).</li>
 * </ul>
 */
public final class BrRespawn {
	private record Pending(long reviveTick) {
	}

	record Left(long deadline, List<ItemStack> items, BlockPos pos) {
	}

	private static final int CHEST_SEARCH = 3;
	public static final int FORCE_RESPAWN_TICKS = 300;
	/** 사망 화면인 채로 처음 확인된 tick */
	private static final Map<UUID, Long> DEAD_SINCE = ServerMemory.map();
	private static final Map<UUID, Pending> WAITING = ServerMemory.map();
	private static final Map<UUID, BlockPos> DEATH_POS = ServerMemory.map();
	private static final Map<UUID, Left> LEFT = ServerMemory.map();

	private BrRespawn() {
	}

	/** 배틀로얄 참가자로 진행 중이면 인벤토리 유지. */
	public static boolean keepsInventory(ServerPlayer player) {
		GameState state = GameState.get(player.level().getServer());
		return state.battleRoyale() && state.phase() == GamePhase.RUNNING
				&& state.battleRoyaleRun().participant(player.getStringUUID());
	}

	static void onDeath(ServerPlayer player) {
		DEATH_POS.put(player.getUUID(), player.blockPosition());
	}

	/** 목숨이 남은 참가자가 부활했을 때. 대기 시간이 있으면 관전으로 기다린다. */
	static void onRespawn(ServerPlayer player, BattleRoyaleSettings settings) {
		int delay = settings.options().respawnDelaySeconds();
		if (delay <= 0) {
			BattleRoyale.respawnInsideBorder(player, settings);
			return;
		}
		BattleRoyale.spectate(player);
		BlockPos death = DEATH_POS.remove(player.getUUID());
		if (death != null) {
			ServerLevel level = player.level().getServer().overworld();
			player.teleportTo(level, death.getX() + 0.5, death.getY() + 1.5, death.getZ() + 0.5, Set.of(), player.getYRot(),
					player.getXRot(), true);
		}
		WAITING.put(player.getUUID(), new Pending(player.level().getServer().getTickCount() + delay * 20L));
	}

	public static boolean waiting(ServerPlayer player) {
		return WAITING.containsKey(player.getUUID());
	}

	/** 1초마다: 부활 대기 카운트다운·부활, 접속 끊김 탈락. */
	static void tickSecond(MinecraftServer server) {
		tickSecond(server, server.getTickCount());
	}

	static void tickSecond(MinecraftServer server, long now) {
		GameState state = GameState.get(server);
		if (!BattleRoyale.isRunning(state)) {
			WAITING.clear();
			LEFT.clear();
			DEAD_SINCE.clear();
			return;
		}
		BattleRoyaleSettings settings = state.battleRoyaleSettings();
		checkAbsent(server, state, now);
		for (UUID id : List.copyOf(WAITING.keySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null) {
				continue;
			}
			long left = WAITING.get(id).reviveTick() - now;
			if (left > 0) {
				player.sendSystemMessage(Component.translatable("mayhem.br.respawn_in", (int) ((left + 19) / 20)), true);
				continue;
			}
			WAITING.remove(id);
			if (state.battleRoyaleRun().livesOf(id.toString()) > 0) {
				player.setGameMode(GameType.SURVIVAL);
				BattleRoyale.respawnInsideBorder(player, settings);
				com.mayhem.augment.SimplePassives.revived(player);
			}
		}
		for (UUID id : List.copyOf(LEFT.keySet())) {
			Left left = LEFT.get(id);
			if (now < left.deadline()) {
				continue;
			}
			LEFT.remove(id);
			forfeit(server, id, left);
		}
	}

	/** 남은 목숨이 있는데 싸우고 있지 않은 참가자: 사망 화면에 머무는 사람은 부활시키고, 기록 없이 나가 있는 사람은 탈락 시간을 잰다 */
	private static void checkAbsent(MinecraftServer server, GameState state, long now) {
		int seconds = state.battleRoyaleSettings().options().disconnectSeconds();
		for (Map.Entry<String, Integer> entry : state.battleRoyaleRun().lives().entrySet()) {
			if (entry.getValue() <= 0) {
				continue;
			}
			UUID id = UUID.fromString(entry.getKey());
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null) {
				DEAD_SINCE.remove(id);
				if (seconds > 0) {
					// 서버 재시작 등으로 기록이 없다: 가진 아이템을 모르므로 상자는 만들지 않는다
					LEFT.putIfAbsent(id, new Left(now + seconds * 20L, List.of(), server.overworld().getRespawnData().pos()));
				}
			} else if (!player.isDeadOrDying()) {
				DEAD_SINCE.remove(id);
			} else if (now - DEAD_SINCE.computeIfAbsent(id, k -> now) >= FORCE_RESPAWN_TICKS) {
				DEAD_SINCE.remove(id);
				PlayerReset.respawnIfDead(player);
			}
		}
	}

	static void forfeit(MinecraftServer server, UUID id, Left left) {
		GameState state = GameState.get(server);
		BattleRoyaleRun run = state.battleRoyaleRun();
		String uuid = id.toString();
		if (run.livesOf(uuid) <= 0) {
			return;
		}
		state.setBattleRoyaleRun(run.withLives(uuid, 0).withForfeited(uuid, !left.items().isEmpty()));
		dropChest(server.overworld(), left.pos(), left.items());
		String name = run.names().getOrDefault(uuid, uuid);
		Mayhem.LOGGER.info("{} eliminated for leaving the battle royale", name);
		server.getPlayerList().broadcastSystemMessage(Component.translatable("mayhem.br.left_eliminated", name,
				state.battleRoyaleRun().aliveCount()), false);
		BattleRoyale.checkWinner(server);
	}

	/** 아이템을 그 자리(막혀 있으면 가까운 빈칸) 상자에 넣는다. 다른 블록은 덮어쓰지 않고, 빈칸이 없으면 바닥에 떨어뜨린다. */
	static void dropChest(ServerLevel level, BlockPos pos, List<ItemStack> items) {
		List<ItemStack> rest = new ArrayList<>(items.stream().filter(s -> !s.isEmpty()).toList());
		BlockPos center = pos.atY(Math.clamp(pos.getY(), level.getMinY(), level.getMaxY()));
		for (BlockPos cursor : BlockPos.withinManhattan(center, CHEST_SEARCH)) {
			if (rest.isEmpty()) {
				return;
			}
			BlockPos at = cursor.immutable();
			if (level.isOutsideBuildHeight(at) || !level.getBlockState(at).canBeReplaced()) {
				continue;
			}
			level.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
			if (level.getBlockEntity(at) instanceof ChestBlockEntity chest) {
				for (int slot = 0; slot < chest.getContainerSize() && !rest.isEmpty(); slot++) {
					chest.setItem(slot, rest.removeFirst());
				}
			}
		}
		rest.forEach(stack -> Block.popResource(level, center, stack));
	}

	static void onDisconnect(ServerPlayer player) {
		GameState state = GameState.get(player.level().getServer());
		int seconds = state.battleRoyaleSettings().options().disconnectSeconds();
		if (!BattleRoyale.isRunning(state) || seconds <= 0 || player.gameMode() == GameType.SPECTATOR && !waiting(player)
				|| state.battleRoyaleRun().livesOf(player.getStringUUID()) <= 0) {
			return;
		}
		List<ItemStack> items = new ArrayList<>();
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			items.add(player.getInventory().getItem(i).copy());
		}
		LEFT.put(player.getUUID(), new Left(player.level().getServer().getTickCount() + seconds * 20L, items,
				player.level() == player.level().getServer().overworld() ? player.blockPosition()
						: player.level().getServer().overworld().getRespawnData().pos()));
	}

	/** 접속 시: 기다리던 탈락을 취소하거나, 이미 탈락했으면 상자로 옮긴 인벤토리를 비운다. */
	static void onJoin(ServerPlayer player) {
		LEFT.remove(player.getUUID());
		GameState state = GameState.get(player.level().getServer());
		if (state.battleRoyaleRun().forfeited().contains(player.getStringUUID())) {
			player.getInventory().clearContent();
			state.setBattleRoyaleRun(state.battleRoyaleRun().withForfeited(player.getStringUUID(), false));
		}
		if (BattleRoyale.isRunning(state) && player.gameMode() == GameType.SPECTATOR && !waiting(player)
				&& state.battleRoyaleRun().livesOf(player.getStringUUID()) > 0) {
			// 서버가 다시 켜지는 등으로 대기 기록이 사라진 경우 바로 부활
			player.setGameMode(GameType.SURVIVAL);
			BattleRoyale.respawnInsideBorder(player, state.battleRoyaleSettings());
		}
	}

	static void reset() {
		WAITING.clear();
		DEATH_POS.clear();
		LEFT.clear();
		DEAD_SINCE.clear();
	}
}
