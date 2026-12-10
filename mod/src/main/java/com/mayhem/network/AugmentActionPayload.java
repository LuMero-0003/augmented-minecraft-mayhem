package com.mayhem.network;

import com.mayhem.Mayhem;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: 증강 선택 화면에서의 요청. 서버가 AugmentService로 검증·처리한다. */
public record AugmentActionPayload(Action action, int slot) implements CustomPacketPayload {
	public static final Type<AugmentActionPayload> TYPE = new Type<>(Mayhem.id("augment_action"));

	public static final StreamCodec<ByteBuf, AugmentActionPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT.map(i -> Action.values()[Math.floorMod(i, Action.values().length)], Action::ordinal),
			AugmentActionPayload::action,
			ByteBufCodecs.VAR_INT, AugmentActionPayload::slot,
			AugmentActionPayload::new);

	public enum Action {
		OPEN,
		REROLL,
		PICK,
		/** 열린 후보를 포기하고 증강 조각을 받는다. slot은 쓰지 않는다. */
		FORFEIT,
		/** 보유 현황 화면용 전체 플레이어 목록 요청. slot은 쓰지 않는다. */
		ROSTER
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
