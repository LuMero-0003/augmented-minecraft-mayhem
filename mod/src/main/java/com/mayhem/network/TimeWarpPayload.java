package com.mayhem.network;

import com.mayhem.Mayhem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: 시간 감속 배율(1 = 정상). 클라이언트가 자기 tick 속도를 그만큼 늦춘다(combat/TimeWarp). */
public record TimeWarpPayload(float factor) implements CustomPacketPayload {
	public static final Type<TimeWarpPayload> TYPE = new Type<>(Mayhem.id("time_warp"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TimeWarpPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.FLOAT, TimeWarpPayload::factor,
			TimeWarpPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
