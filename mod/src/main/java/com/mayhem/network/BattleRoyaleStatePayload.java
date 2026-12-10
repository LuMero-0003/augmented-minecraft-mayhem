package com.mayhem.network;

import com.mayhem.Mayhem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C: 배틀로얄 HUD 정보(서버 계산). active=false면 숨긴다.
 *
 * @param stage         다음(또는 진행 중) 자기장 단계, 1부터. phases보다 크면 마지막 크기 고정
 * @param secondsToNext 대기 중이면 축소 시작까지, 축소 중이면 축소 끝까지 남은 초
 * @param ended         게임 종료(타이머 대신 종료 표시)
 */
public record BattleRoyaleStatePayload(boolean active, int lives, int alive, int stage, int phases, boolean shrinking,
		int secondsToNext, int peaceSeconds, int borderSize, boolean ended) implements CustomPacketPayload {
	public static final Type<BattleRoyaleStatePayload> TYPE = new Type<>(Mayhem.id("battle_royale_state"));
	public static final BattleRoyaleStatePayload INACTIVE = new BattleRoyaleStatePayload(false, 0, 0, 0, 0, false, 0, 0, 0, false);

	private record Counts(boolean active, int lives, int alive, int stage, int phases) {
	}

	private record Timer(boolean shrinking, int secondsToNext, int peaceSeconds, int borderSize, boolean ended) {
	}

	private static final StreamCodec<RegistryFriendlyByteBuf, Counts> COUNTS = StreamCodec.composite(
			ByteBufCodecs.BOOL, Counts::active,
			ByteBufCodecs.VAR_INT, Counts::lives,
			ByteBufCodecs.VAR_INT, Counts::alive,
			ByteBufCodecs.VAR_INT, Counts::stage,
			ByteBufCodecs.VAR_INT, Counts::phases,
			Counts::new);

	private static final StreamCodec<RegistryFriendlyByteBuf, Timer> TIMER = StreamCodec.composite(
			ByteBufCodecs.BOOL, Timer::shrinking,
			ByteBufCodecs.VAR_INT, Timer::secondsToNext,
			ByteBufCodecs.VAR_INT, Timer::peaceSeconds,
			ByteBufCodecs.VAR_INT, Timer::borderSize,
			ByteBufCodecs.BOOL, Timer::ended,
			Timer::new);

	public static final StreamCodec<RegistryFriendlyByteBuf, BattleRoyaleStatePayload> CODEC = StreamCodec.composite(
			COUNTS, p -> new Counts(p.active, p.lives, p.alive, p.stage, p.phases),
			TIMER, p -> new Timer(p.shrinking, p.secondsToNext, p.peaceSeconds, p.borderSize, p.ended),
			(c, t) -> new BattleRoyaleStatePayload(c.active, c.lives, c.alive, c.stage, c.phases, t.shrinking,
					t.secondsToNext, t.peaceSeconds, t.borderSize, t.ended));

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
