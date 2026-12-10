package com.mayhem.network;

import com.mayhem.Mayhem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: 액티브 슬롯(0~2) 사용 요청. 서버가 보유·쿨다운·상태를 검사한다. */
public record UseActivePayload(int slot) implements CustomPacketPayload {
	public static final Type<UseActivePayload> TYPE = new Type<>(Mayhem.id("use_active"));

	public static final StreamCodec<RegistryFriendlyByteBuf, UseActivePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, UseActivePayload::slot,
			UseActivePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
