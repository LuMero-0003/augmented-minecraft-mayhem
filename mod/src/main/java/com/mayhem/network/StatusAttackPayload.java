package com.mayhem.network;

import com.mayhem.Mayhem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C status window: attack damage of nearby living entities (vanilla does not sync attack damage to the client).
 * {@code pets} = entities to show to the owner (summons and tamed animals).
 */
public record StatusAttackPayload(List<Integer> ids, List<Float> attack, List<Integer> pets) implements CustomPacketPayload {
	public static final int MAX = 256;
	public static final Type<StatusAttackPayload> TYPE = new Type<>(Mayhem.id("status_attack"));
	public static final StreamCodec<RegistryFriendlyByteBuf, StatusAttackPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.<RegistryFriendlyByteBuf, Integer, List<Integer>>collection(ArrayList::new, ByteBufCodecs.VAR_INT, MAX),
			StatusAttackPayload::ids,
			ByteBufCodecs.<RegistryFriendlyByteBuf, Float, List<Float>>collection(ArrayList::new, ByteBufCodecs.FLOAT, MAX),
			StatusAttackPayload::attack,
			ByteBufCodecs.<RegistryFriendlyByteBuf, Integer, List<Integer>>collection(ArrayList::new, ByteBufCodecs.VAR_INT, MAX),
			StatusAttackPayload::pets,
			StatusAttackPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
