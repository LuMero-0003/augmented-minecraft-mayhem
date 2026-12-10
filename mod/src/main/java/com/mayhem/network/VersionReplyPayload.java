package com.mayhem.network;

import com.mayhem.Mayhem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 설정(configuration) 단계 C2S: 클라이언트 모드 버전. */
public record VersionReplyPayload(String version) implements CustomPacketPayload {
	public static final Type<VersionReplyPayload> TYPE = new Type<>(Mayhem.id("version_reply"));
	public static final StreamCodec<FriendlyByteBuf, VersionReplyPayload> CODEC =
			ByteBufCodecs.stringUtf8(64).map(VersionReplyPayload::new, VersionReplyPayload::version).cast();

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
