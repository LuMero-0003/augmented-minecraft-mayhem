package com.mayhem.network;

import com.mayhem.Mayhem;
import com.mayhem.game.ClearSettings;
import com.mayhem.game.GamePhase;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: 관리자 메뉴 표시용 게임 상태·설정. open이면 클라이언트가 메뉴를 연다. 관리자에게만 보낸다. */
public record AdminStatePayload(boolean open, GamePhase phase, boolean battleRoyale, long elapsedTicks, int threat,
		AdminSettings settings, ClearSettings clear, List<String> players, List<String> presets,
		List<net.minecraft.resources.Identifier> augments)
		implements CustomPacketPayload {
	public static final Type<AdminStatePayload> TYPE = new Type<>(Mayhem.id("admin_state"));

	public static final StreamCodec<ByteBuf, AdminStatePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, AdminStatePayload::open,
			ByteBufCodecs.VAR_INT.map(i -> GamePhase.values()[i], GamePhase::ordinal), AdminStatePayload::phase,
			ByteBufCodecs.BOOL, AdminStatePayload::battleRoyale,
			ByteBufCodecs.VAR_LONG, AdminStatePayload::elapsedTicks,
			ByteBufCodecs.VAR_INT, AdminStatePayload::threat,
			AdminSettings.STREAM_CODEC, AdminStatePayload::settings,
			AdminSettings.CLEAR_SETTINGS, AdminStatePayload::clear,
			ByteBufCodecs.<ByteBuf, String, List<String>>collection(ArrayList::new, ByteBufCodecs.stringUtf8(64), 256),
			AdminStatePayload::players,
			ByteBufCodecs.<ByteBuf, String, List<String>>collection(ArrayList::new, ByteBufCodecs.stringUtf8(32), 256),
			AdminStatePayload::presets,
			ByteBufCodecs.<ByteBuf, net.minecraft.resources.Identifier, List<net.minecraft.resources.Identifier>>collection(
					ArrayList::new, net.minecraft.resources.Identifier.STREAM_CODEC, 4096),
			AdminStatePayload::augments,
			AdminStatePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
