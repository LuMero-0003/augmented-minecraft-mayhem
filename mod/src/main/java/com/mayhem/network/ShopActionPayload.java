package com.mayhem.network;

import com.mayhem.Mayhem;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S: 상점 열기 요청 / 품목 구매. 서버가 단계·품목·조각을 검증한다. */
public record ShopActionPayload(Action action, Identifier entry) implements CustomPacketPayload {
	public static final Type<ShopActionPayload> TYPE = new Type<>(Mayhem.id("shop_action"));

	public static final StreamCodec<ByteBuf, ShopActionPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT.map(i -> Action.values()[Math.floorMod(i, Action.values().length)], Action::ordinal),
			ShopActionPayload::action,
			Identifier.STREAM_CODEC, ShopActionPayload::entry,
			ShopActionPayload::new);

	public enum Action {
		/** entry는 쓰지 않는다. */
		OPEN,
		BUY
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
