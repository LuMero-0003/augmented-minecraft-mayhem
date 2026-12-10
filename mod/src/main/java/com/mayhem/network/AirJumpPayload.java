package com.mayhem.network;

import com.mayhem.Mayhem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: 공중에서 추가 점프를 했다는 알림. 서버가 남은 공중 점프 수를 검사하고 낙하 거리를 초기화한다. */
public record AirJumpPayload() implements CustomPacketPayload {
	public static final AirJumpPayload INSTANCE = new AirJumpPayload();
	public static final Type<AirJumpPayload> TYPE = new Type<>(Mayhem.id("air_jump"));
	public static final StreamCodec<RegistryFriendlyByteBuf, AirJumpPayload> CODEC = StreamCodec.unit(INSTANCE);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
