package com.mayhem.network;

import com.mayhem.Mayhem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: 주변의 감지 대상 광석 위치(서버 판정, OreSense). 빈 목록이면 강조를 끈다. */
public record OreSensePayload(List<BlockPos> positions) implements CustomPacketPayload {
	public static final int MAX = 64;
	public static final Type<OreSensePayload> TYPE = new Type<>(Mayhem.id("ore_sense"));
	public static final StreamCodec<RegistryFriendlyByteBuf, OreSensePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.<RegistryFriendlyByteBuf, BlockPos, List<BlockPos>>collection(ArrayList::new, BlockPos.STREAM_CODEC, MAX),
			OreSensePayload::positions,
			OreSensePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
