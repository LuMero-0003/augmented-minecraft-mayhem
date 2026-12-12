package com.mayhem.network;

import com.mayhem.Mayhem;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C: 내가 준 피해(피해량 표시, {@link com.mayhem.combat.DamageCredit}). 때린 본인에게만 보낸다.
 * kind = DamageCredit.Kind 순번, critMultiplier = 증강 치명타 배율(없으면 1), vanillaCrit = 바닐라 낙하 치명타.
 */
public record DamageNumberPayload(int entityId, float x, float y, float z, float amount, byte kind,
		float critMultiplier, boolean vanillaCrit) implements CustomPacketPayload {
	public static final Type<DamageNumberPayload> TYPE = new Type<>(Mayhem.id("damage_number"));

	public static final StreamCodec<ByteBuf, DamageNumberPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, DamageNumberPayload::entityId,
			ByteBufCodecs.FLOAT, DamageNumberPayload::x,
			ByteBufCodecs.FLOAT, DamageNumberPayload::y,
			ByteBufCodecs.FLOAT, DamageNumberPayload::z,
			ByteBufCodecs.FLOAT, DamageNumberPayload::amount,
			ByteBufCodecs.BYTE, DamageNumberPayload::kind,
			ByteBufCodecs.FLOAT, DamageNumberPayload::critMultiplier,
			ByteBufCodecs.BOOL, DamageNumberPayload::vanillaCrit,
			DamageNumberPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
