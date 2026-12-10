package com.mayhem.network;

import com.mayhem.Mayhem;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C: 게임 종료 결과(서버 계산, 표시 전용). 받으면 결과 화면을 연다.
 *
 * @param headline      종료 사유 문구(협동 클리어·개인전 승자·배틀로얄 우승 등)
 * @param durationTicks 진행 시간(RUNNING tick)
 */
public record GameResultPayload(Component headline, boolean battleRoyale, long durationTicks, List<Entry> players)
		implements CustomPacketPayload {
	public static final Type<GameResultPayload> TYPE = new Type<>(Mayhem.id("game_result"));

	public static final StreamCodec<RegistryFriendlyByteBuf, GameResultPayload> CODEC = StreamCodec.composite(
			ComponentSerialization.STREAM_CODEC, GameResultPayload::headline,
			ByteBufCodecs.BOOL, GameResultPayload::battleRoyale,
			ByteBufCodecs.VAR_LONG, GameResultPayload::durationTicks,
			Entry.CODEC.<RegistryFriendlyByteBuf>cast().apply(ByteBufCodecs.list(256)), GameResultPayload::players,
			GameResultPayload::new);

	/** @param level 증강 레벨. 퇴장한 플레이어는 -1(증강 정보 없음) */
	public record Entry(String name, boolean winner, int mobKills, int playerKills, int deaths, int level,
			List<AugmentRosterPayload.Owned> owned) {
		public static final StreamCodec<ByteBuf, Entry> CODEC = StreamCodec.composite(
				ByteBufCodecs.stringUtf8(64), Entry::name,
				ByteBufCodecs.BOOL, Entry::winner,
				ByteBufCodecs.VAR_INT, Entry::mobKills,
				ByteBufCodecs.VAR_INT, Entry::playerKills,
				ByteBufCodecs.VAR_INT, Entry::deaths,
				ByteBufCodecs.VAR_INT, Entry::level,
				ByteBufCodecs.<ByteBuf, AugmentRosterPayload.Owned, List<AugmentRosterPayload.Owned>>collection(
						ArrayList::new, AugmentRosterPayload.Owned.CODEC, 1024), Entry::owned,
				Entry::new);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
