package com.mayhem.network;

import com.mayhem.Mayhem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: 간이 대장간 화면에서 휠로 기능 바꾸기(next=true면 다음). 서버가 열린 화면·아이템을 검사한다. */
public record ForgeSwitchPayload(boolean next) implements CustomPacketPayload {
	public static final Type<ForgeSwitchPayload> TYPE = new Type<>(Mayhem.id("forge_switch"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ForgeSwitchPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, ForgeSwitchPayload::next,
			ForgeSwitchPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
