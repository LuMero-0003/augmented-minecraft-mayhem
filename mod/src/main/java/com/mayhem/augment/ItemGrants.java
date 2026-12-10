package com.mayhem.augment;

import com.mayhem.Mayhem;
import com.mayhem.augment.effect.GrantItemEffect;
import com.mayhem.game.GamePhase;
import com.mayhem.game.GameState;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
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

	private ItemGrants() {
	}

	public static void register() {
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

	/** 아직 이번 게임에 주지 않았으면 지급한다. 인벤토리가 가득 차면 발밑에 떨군다. */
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
		if (!player.getInventory().add(stack)) {
			player.spawnAtLocation(player.level(), stack);
		}
		Mayhem.LOGGER.info("Granted {} x{} to {} ({})", effect.item(), effect.count(), player.getPlainTextName(), key);
	}
}
