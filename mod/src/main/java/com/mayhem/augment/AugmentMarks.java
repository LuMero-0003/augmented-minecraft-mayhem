package com.mayhem.augment;

import com.mayhem.Mayhem;
import com.mayhem.game.GameState;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.level.ServerPlayer;

/**
 * 게임별 플레이어 정수 기록(2026-12-13): 상점 구매 횟수, 보험·역행 남은 횟수, 대기만성 시작 레벨 등.
 * 플레이어 첨부 {@code mayhem:augment_marks}(영구, 사망 시 복사). game_id가 바뀌면 비운 것으로 본다.
 */
public final class AugmentMarks {
	public record Data(int gameId, Map<String, Integer> values) {
		public static final Data EMPTY = new Data(0, Map.of());
		public static final Codec<Data> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.INT.optionalFieldOf("game_id", 0).forGetter(Data::gameId),
				Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("values", Map.of()).forGetter(Data::values)
		).apply(instance, Data::new));
	}

	public static final AttachmentType<Data> ATTACHMENT = AttachmentRegistry.<Data>builder()
			.persistent(Data.CODEC)
			.copyOnDeath()
			.initializer(() -> Data.EMPTY)
			.buildAndRegister(Mayhem.id("augment_marks"));

	private AugmentMarks() {
	}

	private static Data current(ServerPlayer player) {
		int gameId = GameState.get(player.level().getServer()).gameId();
		Data data = player.getAttachedOrElse(ATTACHMENT, Data.EMPTY);
		return data.gameId() == gameId ? data : new Data(gameId, Map.of());
	}

	/** 이번 게임 값(없으면 fallback) */
	public static int get(ServerPlayer player, String key, int fallback) {
		return current(player).values().getOrDefault(key, fallback);
	}

	public static boolean has(ServerPlayer player, String key) {
		return current(player).values().containsKey(key);
	}

	public static void set(ServerPlayer player, String key, int value) {
		Data data = current(player);
		Map<String, Integer> values = new HashMap<>(data.values());
		values.put(key, value);
		player.setAttached(ATTACHMENT, new Data(data.gameId(), Map.copyOf(values)));
	}

	public static int add(ServerPlayer player, String key, int delta) {
		int value = get(player, key, 0) + delta;
		set(player, key, value);
		return value;
	}

	public static void init() {
	}
}
