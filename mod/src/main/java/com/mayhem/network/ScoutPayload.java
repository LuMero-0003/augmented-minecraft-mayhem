package com.mayhem.network;

import com.mayhem.Mayhem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C 정찰병: 망원경으로 표시한 개체 id(벽 너머 발광)와 그중 붉게 보일 적 플레이어 id. */
public record ScoutPayload(List<Integer> entityIds, List<Integer> redIds) implements CustomPacketPayload {
	public static final int MAX = 64;
	public static final Type<ScoutPayload> TYPE = new Type<>(Mayhem.id("scout"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ScoutPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.<RegistryFriendlyByteBuf, Integer, List<Integer>>collection(ArrayList::new, ByteBufCodecs.VAR_INT, MAX),
			ScoutPayload::entityIds,
			ByteBufCodecs.<RegistryFriendlyByteBuf, Integer, List<Integer>>collection(ArrayList::new, ByteBufCodecs.VAR_INT, MAX),
			ScoutPayload::redIds,
			ScoutPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
