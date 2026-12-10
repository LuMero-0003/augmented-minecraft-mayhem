package com.mayhem.network;

import com.mayhem.Mayhem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 설정(configuration) 단계 S2C: 서버 모드 버전. 클라이언트는 {@link VersionReplyPayload}로 자기 버전을 답한다. */
public record VersionCheckPayload(String version) implements CustomPacketPayload {
	public static final Type<VersionCheckPayload> TYPE = new Type<>(Mayhem.id("version_check"));
	public static final StreamCodec<FriendlyByteBuf, VersionCheckPayload> CODEC =
			ByteBufCodecs.stringUtf8(64).map(VersionCheckPayload::new, VersionCheckPayload::version).cast();

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
