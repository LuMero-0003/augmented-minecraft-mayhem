package com.mayhem.augment;

import com.mayhem.Mayhem;
import com.mayhem.game.ClearSettings;
import com.mayhem.game.GamePhase;
import com.mayhem.game.GameState;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * 에메랄드(히든) 증강: 증강 JSON {@code unlock} 조건을 1초마다 판정해, 달성하면 그 증강 카드 1장을 제시한다
 * ({@link AugmentService#openEmerald}, 다른 후보가 열려 있거나 전투 중이면 대기열에서 기다림).
 * 협동은 플레이어마다 게임당 1번, 개인전·배틀로얄은 게임마다 선착순 1명(카드가 정해지는 순간 그 플레이어 몫, 포기해도 넘어가지 않음).
 * 얻기 전에는 존재를 알리지 않고, 고르면 서버 전체에 이름과 조건만 공지한다(효과 비공개).
 * 플레이어별 진행은 첨부 {@code mayhem:emerald}(영구), 선착순 기록은 SavedData {@code mayhem:emerald_claims}.
 */
public final class EmeraldUnlocks {
	/** @param unlocked 이번 게임에 조건을 달성해 자기 몫이 된 증강, @param pending 아직 카드로 제시하지 못한 것, @param base 통계 기준값 */
	public record Progress(int gameId, Set<Identifier> unlocked, List<Identifier> pending, Map<String, Integer> base) {
		public static final Progress EMPTY = new Progress(0, Set.of(), List.of(), Map.of());
		public static final Codec<Progress> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.INT.optionalFieldOf("game_id", 0).forGetter(Progress::gameId),
				Identifier.CODEC.listOf().xmap(l -> (Set<Identifier>) new LinkedHashSet<>(l), s -> List.copyOf(s))
						.optionalFieldOf("unlocked", Set.of()).forGetter(Progress::unlocked),
				Identifier.CODEC.listOf().optionalFieldOf("pending", List.of()).forGetter(Progress::pending),
				Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("base", Map.of()).forGetter(Progress::base)
		).apply(instance, Progress::new));
	}

	public static final AttachmentType<Progress> ATTACHMENT = AttachmentRegistry.<Progress>builder()
			.persistent(Progress.CODEC)
			.copyOnDeath()
			.initializer(() -> Progress.EMPTY)
			.buildAndRegister(Mayhem.id("emerald"));

	/** 개인전·배틀로얄 선착순 기록(증강 id → 플레이어 UUID 문자열), 게임이 바뀌면 비운다. */
	public static final class Claims extends SavedData {
		public static final Codec<Claims> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.INT.optionalFieldOf("game_id", 0).forGetter(c -> c.gameId),
				Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("claims", Map.of()).forGetter(c -> c.claims)
		).apply(instance, Claims::new));
		public static final SavedDataType<Claims> TYPE = new SavedDataType<>(Mayhem.id("emerald_claims"), Claims::new,
				CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

		private int gameId;
		private final Map<String, String> claims;

		private Claims() {
			this(0, Map.of());
		}

		private Claims(int gameId, Map<String, String> claims) {
			this.gameId = gameId;
			this.claims = new HashMap<>(claims);
		}

		static Claims get(MinecraftServer server) {
			Claims claims = server.getDataStorage().computeIfAbsent(TYPE);
			int current = GameState.get(server).gameId();
			if (claims.gameId != current) {
				claims.gameId = current;
				claims.claims.clear();
				claims.setDirty();
			}
			return claims;
		}
	}

	private EmeraldUnlocks() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0 && GameState.get(server).phase() == GamePhase.RUNNING) {
				server.getPlayerList().getPlayers().forEach(EmeraldUnlocks::tick);
			}
		});
	}

	public static Progress progress(ServerPlayer player) {
		Progress progress = player.getAttachedOrCreate(ATTACHMENT);
		int gameId = GameState.get(player.level().getServer()).gameId();
		if (progress.gameId() != gameId) {
			progress = new Progress(gameId, Set.of(), List.of(), Map.of());
			player.setAttached(ATTACHMENT, progress);
		}
		return progress;
	}

	/** 선착순(개인전·배틀로얄)인지. */
	public static boolean firstComeOnly(MinecraftServer server) {
		GameState state = GameState.get(server);
		return state.battleRoyale() || state.clearSettings().mode() == ClearSettings.Mode.SOLO;
	}

	public static void tick(ServerPlayer player) {
		if (player.isSpectator() || !player.isAlive()) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		Progress progress = progress(player);
		Set<Identifier> unlocked = new LinkedHashSet<>(progress.unlocked());
		List<Identifier> pending = new ArrayList<>(progress.pending());
		Map<String, Integer> base = new HashMap<>(progress.base());
		boolean battleRoyale = GameState.get(server).battleRoyale();
		boolean firstCome = firstComeOnly(server);
		Claims claims = firstCome ? Claims.get(server) : null;
		boolean changed = false;
		for (Holder.Reference<AugmentDefinition> holder : AugmentRegistry.lookup(server).listElements().toList()) {
			AugmentDefinition def = holder.value();
			Identifier id = holder.key().identifier();
			if (def.tier() != AugmentTier.EMERALD || def.unlock().isEmpty() || !def.mode().allows(battleRoyale)
					|| unlocked.contains(id) || AugmentService.data(player).stacks(id) > 0
					|| (claims != null && claims.claims.containsKey(id.toString()))) {
				continue;
			}
			UnlockCondition condition = def.unlock().get();
			int value = condition.value(player);
			if (condition.type().counted()) {
				Integer start = base.get(condition.statKey());
				if (start == null) {
					base.put(condition.statKey(), value);
					changed = true;
					continue;
				}
				value -= start;
			}
			if (value < condition.goal()) {
				continue;
			}
			unlocked.add(id);
			pending.add(id);
			changed = true;
			if (claims != null) {
				claims.claims.put(id.toString(), player.getUUID().toString());
				claims.setDirty();
			}
			player.sendSystemMessage(Component.translatable("mayhem.emerald.found").withStyle(ChatFormatting.GREEN), false);
			player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS,
					1F, 1.2F);
			Mayhem.LOGGER.info("{} unlocked emerald augment {}", player.getPlainTextName(), id);
		}
		if (!pending.isEmpty() && AugmentService.openEmerald(player, pending.getFirst())) {
			pending.removeFirst();
			changed = true;
		}
		if (changed) {
			player.setAttached(ATTACHMENT, new Progress(progress.gameId(), unlocked, pending, base));
		}
	}

	/** 에메랄드 증강을 고르면 서버 전체에 이름과 조건을 공지한다(효과는 알리지 않음). */
	static void announce(ServerPlayer player, Identifier augment) {
		MinecraftServer server = player.level().getServer();
		Optional<UnlockCondition> condition = AugmentRegistry.get(server, augment).flatMap(AugmentDefinition::unlock);
		Component name = Component.translatable("augment." + augment.getNamespace() + "." + augment.getPath())
				.withStyle(style -> style.withColor(0x3DDC84));
		Component message = Component.translatable("mayhem.emerald.announce", player.getDisplayName(), name,
				condition.map(c -> c.describe(server)).orElse(Component.literal("?"))).withStyle(ChatFormatting.GREEN);
		server.getPlayerList().broadcastSystemMessage(message, false);
		for (ServerPlayer other : server.getPlayerList().getPlayers()) {
			other.level().playSound(null, other.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.3F);
		}
	}
}
