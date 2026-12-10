package com.mayhem.network;

import com.mayhem.Mayhem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: 서버가 판정한 연출을 받은 플레이어 화면에 재생한다(후처리). cue는 클라이언트 연출 이름, ticks는 길이. */
public record VisualCuePayload(String cue, int ticks) implements CustomPacketPayload {
	public static final Type<VisualCuePayload> TYPE = new Type<>(Mayhem.id("visual_cue"));

	public static final StreamCodec<RegistryFriendlyByteBuf, VisualCuePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(64), VisualCuePayload::cue,
			ByteBufCodecs.VAR_INT, VisualCuePayload::ticks,
			VisualCuePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
