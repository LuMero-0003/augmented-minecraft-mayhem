package com.mayhem.music;

import com.mayhem.Mayhem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: 붐박스를 든 채 웅크리고 좌클릭(이전 음반). 서버가 주 손 붐박스를 확인한다. */
public record BoomboxPayload() implements CustomPacketPayload {
	public static final BoomboxPayload INSTANCE = new BoomboxPayload();
	public static final Type<BoomboxPayload> TYPE = new Type<>(Mayhem.id("boombox_previous"));
	public static final StreamCodec<RegistryFriendlyByteBuf, BoomboxPayload> CODEC = StreamCodec.unit(INSTANCE);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
