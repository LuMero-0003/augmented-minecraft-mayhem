package com.mayhem.network;

import com.mayhem.Mayhem;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C 미니맵(2026-12-14, 10 tick마다): 켜짐 여부, 배틀로얄 여부와 다음 자기장 크기, 보여 줄 다른 플레이어(야생 = 전원,
 * 배틀로얄 = 팀원), 공용 보급 위치. 지형은 클라이언트가 로드된 청크에서 그린다.
 */
public record MinimapPayload(boolean enabled, boolean battleRoyale, double nextSize, List<Marker> players,
		List<Point> supplies) implements CustomPacketPayload {
	public static final MinimapPayload OFF = new MinimapPayload(false, false, 0, List.of(), List.of());

	public record Marker(String name, int x, int z, int color) {
		public static final StreamCodec<ByteBuf, Marker> CODEC = StreamCodec.composite(
				ByteBufCodecs.stringUtf8(64), Marker::name,
				ByteBufCodecs.VAR_INT, Marker::x,
				ByteBufCodecs.VAR_INT, Marker::z,
				ByteBufCodecs.INT, Marker::color,
				Marker::new);
	}

	public record Point(int x, int y, int z) {
		public static final StreamCodec<ByteBuf, Point> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Point::x,
				ByteBufCodecs.VAR_INT, Point::y,
				ByteBufCodecs.VAR_INT, Point::z,
				Point::new);
	}

	public static final Type<MinimapPayload> TYPE = new Type<>(Mayhem.id("minimap"));
	public static final StreamCodec<ByteBuf, MinimapPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, MinimapPayload::enabled,
			ByteBufCodecs.BOOL, MinimapPayload::battleRoyale,
			ByteBufCodecs.DOUBLE, MinimapPayload::nextSize,
			ByteBufCodecs.<ByteBuf, Marker, List<Marker>>collection(ArrayList::new, Marker.CODEC, 256), MinimapPayload::players,
			ByteBufCodecs.<ByteBuf, Point, List<Point>>collection(ArrayList::new, Point.CODEC, 64), MinimapPayload::supplies,
			MinimapPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}