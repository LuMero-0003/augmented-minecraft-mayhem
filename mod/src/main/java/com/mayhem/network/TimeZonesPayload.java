package com.mayhem.network;

import com.mayhem.Mayhem;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C: 지금 열린 시간 감속 영역 목록(시전자 엔티티 id·반경·배율). 영역이 열리거나 닫힐 때마다 전원에게 보낸다.
 * 클라이언트는 영역 안 개체의 위치 보간을 늘려 느린 움직임을 부드럽게 보인다(combat/TimeWarp).
 */
public record TimeZonesPayload(List<Zone> zones) implements CustomPacketPayload {
	public static final Type<TimeZonesPayload> TYPE = new Type<>(Mayhem.id("time_zones"));

	public record Zone(int owner, float radius, float ratio) {
		public static final StreamCodec<RegistryFriendlyByteBuf, Zone> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Zone::owner,
				ByteBufCodecs.FLOAT, Zone::radius,
				ByteBufCodecs.FLOAT, Zone::ratio,
				Zone::new);
	}

	public static final StreamCodec<RegistryFriendlyByteBuf, TimeZonesPayload> CODEC = StreamCodec.composite(
			Zone.CODEC.apply(ByteBufCodecs.list()), TimeZonesPayload::zones,
			TimeZonesPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
