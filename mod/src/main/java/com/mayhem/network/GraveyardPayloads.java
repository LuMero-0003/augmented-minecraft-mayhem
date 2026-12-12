package com.mayhem.network;

import com.mayhem.Mayhem;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** 묘지 선택 창 패킷({@link com.mayhem.augment.Graveyard}). */
public final class GraveyardPayloads {
	private GraveyardPayloads() {
	}

	/** S2C: 남은 선택 횟수, 고를 수 있는 증강 전체, 창을 바로 열지. */
	public record State(int picks, List<AugmentStatePayload.SlotView> entries, boolean open) implements CustomPacketPayload {
		public static final Type<State> TYPE = new Type<>(Mayhem.id("graveyard_state"));
		public static final StreamCodec<ByteBuf, State> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, State::picks,
				ByteBufCodecs.<ByteBuf, AugmentStatePayload.SlotView, List<AugmentStatePayload.SlotView>>collection(
						ArrayList::new, AugmentStatePayload.SlotView.CODEC, 2048), State::entries,
				ByteBufCodecs.BOOL, State::open,
				State::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** C2S: 목록에서 고른 증강. 서버가 지금 목록에 있는지 다시 확인한다. */
	public record Pick(Identifier augment) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(Mayhem.id("graveyard_pick"));
		public static final StreamCodec<ByteBuf, Pick> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, Pick::augment, Pick::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}
}
