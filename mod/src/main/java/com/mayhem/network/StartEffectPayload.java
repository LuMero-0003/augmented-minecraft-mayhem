package com.mayhem.network;

import com.mayhem.Mayhem;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C: 게임 시작 전 시작 효과 슬롯머신 연출(StartEffects). 결과 효과 id와 슬롯에 돌릴 후보 id 목록.
 * 연출 길이는 서버·클라이언트가 같은 상수(StartEffects.ROLL_TICKS)를 쓴다.
 */
public record StartEffectPayload(List<String> effects, List<String> pool) implements CustomPacketPayload {
	public static final Type<StartEffectPayload> TYPE = new Type<>(Mayhem.id("start_effect"));
	public static final StreamCodec<ByteBuf, StartEffectPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.<ByteBuf, String, List<String>>collection(ArrayList::new, ByteBufCodecs.stringUtf8(64), 8),
			StartEffectPayload::effects,
			ByteBufCodecs.<ByteBuf, String, List<String>>collection(ArrayList::new, ByteBufCodecs.stringUtf8(64), 64),
			StartEffectPayload::pool,
			StartEffectPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}