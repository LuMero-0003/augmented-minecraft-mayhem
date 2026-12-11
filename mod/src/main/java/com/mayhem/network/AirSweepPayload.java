package com.mayhem.network;

import com.mayhem.Mayhem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: 검을 허공에 휘둘렀다는 알림(검사 4단계). 서버가 속성·손에 든 검·공격 충전을 검사한 뒤 휩쓸기를 한다. */
public record AirSweepPayload() implements CustomPacketPayload {
	public static final AirSweepPayload INSTANCE = new AirSweepPayload();
	public static final Type<AirSweepPayload> TYPE = new Type<>(Mayhem.id("air_sweep"));
	public static final StreamCodec<RegistryFriendlyByteBuf, AirSweepPayload> CODEC = StreamCodec.unit(INSTANCE);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
