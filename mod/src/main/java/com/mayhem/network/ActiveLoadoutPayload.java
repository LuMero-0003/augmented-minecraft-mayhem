package com.mayhem.network;

import com.mayhem.Mayhem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S: 액티브 보관함 조작. slot 0~2 = 그 칸에 장착(다른 칸에 있던 것이면 자리 교환, 보관함에서 왔으면 원래 칸의 것은 보관함으로),
 * -1 = 칸에서 빼서 보관함으로, {@link #REFRESH} = 상태만 다시 받기(보관함 화면이 전투·쿨다운 표시를 갱신). 서버가 보유·전투·쿨다운을 검사한다(skill/ActiveLoadout).
 */
public record ActiveLoadoutPayload(Identifier augment, int slot) implements CustomPacketPayload {
	public static final int REFRESH = -2;
	public static final Type<ActiveLoadoutPayload> TYPE = new Type<>(Mayhem.id("active_loadout"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ActiveLoadoutPayload> CODEC = StreamCodec.composite(
			Identifier.STREAM_CODEC, ActiveLoadoutPayload::augment,
			ByteBufCodecs.VAR_INT, ActiveLoadoutPayload::slot,
			ActiveLoadoutPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
