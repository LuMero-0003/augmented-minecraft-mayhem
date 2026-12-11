package com.mayhem.augment;

import com.mayhem.Mayhem;
import com.mayhem.augment.effect.GrantItemEffect;
import com.mayhem.game.GamePhase;
import com.mayhem.game.GameState;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** grant_item 효과 지급 기록(게임마다 효과 1개당 1회). 플레이어 첨부 mayhem:granted_items(영구, 사망 시 복사). */
public final class ItemGrants {
	public record Granted(int gameId, Set<String> keys) {
		public static final Granted EMPTY = new Granted(0, Set.of());
		public static final Codec<Granted> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.INT.optionalFieldOf("game_id", 0).forGetter(Granted::gameId),
				Codec.STRING.listOf().<Set<String>>xmap(HashSet::new, List::copyOf).optionalFieldOf("keys", Set.of())
						.forGetter(Granted::keys)
		).apply(instance, Granted::new));
	}

	public static final AttachmentType<Granted> ATTACHMENT = AttachmentRegistry.<Granted>builder()
			.persistent(Granted.CODEC)
			.copyOnDeath()
			.initializer(() -> Granted.EMPTY)
			.buildAndRegister(Mayhem.id("granted_items"));

	/** 인벤토리가 가득 차서 아직 못 준 아이템(게임 id가 바뀌면 버린다). */
	public record Pending(int gameId, List<ItemStack> items) {
		public static final Pending EMPTY = new Pending(0, List.of());
		public static final Codec<Pending> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.INT.optionalFieldOf("game_id", 0).forGetter(Pending::gameId),
				ItemStack.CODEC.listOf().optionalFieldOf("items", List.of()).forGetter(Pending::items)
		).apply(instance, Pending::new));
	}

	public static final AttachmentType<Pending> PENDING = AttachmentRegistry.<Pending>builder()
			.persistent(Pending.CODEC)
			.copyOnDeath()
			.initializer(() -> Pending.EMPTY)
			.buildAndRegister(Mayhem.id("pending_items"));

	private ItemGrants() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 10 == 0) {
				server.getPlayerList().getPlayers().forEach(ItemGrants::deliverPending);
			}
		});
	}

	/**
	 * 지급: 인벤토리에 넣고, 남은 것은 대기열에 둔다(바닥에 떨구지 않는다). 칸이 생기면 {@link #deliverPending}이 넣는다.
	 */
	public static void give(ServerPlayer player, ItemStack stack) {
		ItemStack rest = stack.copy();
		if (player.isAlive()) {
			insert(player, rest);
		}
		if (rest.isEmpty()) {
			return;
		}
		int gameId = GameState.get(player.level().getServer()).gameId();
		Pending pending = player.getAttachedOrElse(PENDING, Pending.EMPTY);
		List<ItemStack> items = new ArrayList<>(pending.gameId() == gameId ? pending.items() : List.of());
		items.add(rest);
		player.setAttached(PENDING, new Pending(gameId, List.copyOf(items)));
		player.sendSystemMessage(Component.translatable("mayhem.item.queued", rest.getHoverName(), rest.getCount()));
	}

	/** 대기열 앞에서부터 들어가는 만큼 넣는다. */
	public static void deliverPending(ServerPlayer player) {
		Pending pending = player.getAttached(PENDING);
		if (pending == null || pending.items().isEmpty() || !player.isAlive() || player.isSpectator()) {
			return;
		}
		if (pending.gameId() != GameState.get(player.level().getServer()).gameId()) {
			player.removeAttached(PENDING);
			return;
		}
		List<ItemStack> items = new ArrayList<>();
		boolean changed = false;
		for (ItemStack queued : pending.items()) {
			ItemStack rest = queued.copy();
			if (items.isEmpty()) {
				int before = rest.getCount();
				insert(player, rest);
				if (rest.getCount() != before) {
					changed = true;
					player.sendSystemMessage(Component.translatable("mayhem.item.delivered", queued.getHoverName(),
							before - rest.getCount()), true);
				}
			}
			if (!rest.isEmpty()) {
				items.add(rest);
			}
		}
		if (changed) {
			if (items.isEmpty()) {
				player.removeAttached(PENDING);
			} else {
				player.setAttached(PENDING, new Pending(pending.gameId(), List.copyOf(items)));
			}
		}
	}

	/**
	 * 들어갈 칸(같은 아이템이 덜 찬 칸 → 빈 칸)이 있는 만큼만 넣고 stack을 남은 양으로 줄인다.
	 * 바닐라 {@code Inventory.add}는 크리에이티브에서 넘친 양을 지워 버리므로 칸에 직접 넣는다.
	 */
	private static void insert(ServerPlayer player, ItemStack stack) {
		var inventory = player.getInventory();
		while (!stack.isEmpty()) {
			int slot = inventory.getSlotWithRemainingSpace(stack);
			if (slot < 0) {
				slot = inventory.getFreeSlot();
			}
			if (slot < 0) {
				return;
			}
			ItemStack existing = inventory.getItem(slot);
			if (existing.isEmpty()) {
				inventory.setItem(slot, stack.split(Math.min(stack.getCount(), inventory.getMaxStackSize(stack))));
			} else {
				int room = Math.min(existing.getMaxStackSize(), inventory.getMaxStackSize()) - existing.getCount();
				if (room <= 0) {
					return;
				}
				existing.grow(stack.split(Math.min(room, stack.getCount())).getCount());
			}
			inventory.setChanged();
		}
	}

	public static List<ItemStack> pending(ServerPlayer player) {
		return player.getAttachedOrElse(PENDING, Pending.EMPTY).items();
	}

	public static void clearPending(ServerPlayer player) {
		player.removeAttached(PENDING);
	}

	/**
	 * 게임마다 key 1회: 진행 중이고 이번 게임에 아직 쓰지 않은 key면 기록하고 true.
	 * 획득 시 1회 효과(무작위 증강·연금술·폴리모프)가 쓴다.
	 */
	static boolean claim(ServerPlayer player, String key) {
		GameState state = GameState.get(player.level().getServer());
		if (state.phase() != GamePhase.RUNNING) {
			return false;
		}
		Granted granted = player.getAttachedOrElse(ATTACHMENT, Granted.EMPTY);
		Set<String> keys = granted.gameId() == state.gameId() ? new HashSet<>(granted.keys()) : new HashSet<>();
		if (!keys.add(key)) {
			return false;
		}
		player.setAttached(ATTACHMENT, new Granted(state.gameId(), keys));
		return true;
	}

	/** 아직 이번 게임에 주지 않았으면 지급한다. 인벤토리가 가득 차면 대기열에 둔다. */
	static void grant(ServerPlayer player, String key, GrantItemEffect effect) {
		GameState state = GameState.get(player.level().getServer());
		if (state.phase() != GamePhase.RUNNING) {
			return;
		}
		Granted granted = player.getAttachedOrElse(ATTACHMENT, Granted.EMPTY);
		if (granted.gameId() != state.gameId()) {
			granted = new Granted(state.gameId(), Set.of());
		}
		if (granted.keys().contains(key)) {
			return;
		}
		var item = BuiltInRegistries.ITEM.getOptional(effect.item());
		if (item.isEmpty()) {
			Mayhem.LOGGER.warn("grant_item: unknown item {}", effect.item());
			return;
		}
		Set<String> keys = new HashSet<>(granted.keys());
		keys.add(key);
		player.setAttached(ATTACHMENT, new Granted(state.gameId(), keys));
		ItemStack stack = new ItemStack(item.get(), effect.count());
		stack.applyComponents(effect.components());
		give(player, stack);
		Mayhem.LOGGER.info("Granted {} x{} to {} ({})", effect.item(), effect.count(), player.getPlainTextName(), key);
	}
}
