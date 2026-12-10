package com.mayhem.network;

import com.mayhem.Mayhem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: ESP로 벽 너머 발광 테두리를 그릴 엔티티 id(서버 판정). 빈 목록이면 끈다. */
public record EspPayload(List<Integer> entityIds) implements CustomPacketPayload {
	public static final int MAX = 256;
	public static final Type<EspPayload> TYPE = new Type<>(Mayhem.id("esp"));
	public static final StreamCodec<RegistryFriendlyByteBuf, EspPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.<RegistryFriendlyByteBuf, Integer, List<Integer>>collection(ArrayList::new, ByteBufCodecs.VAR_INT, MAX),
			EspPayload::entityIds,
			EspPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
