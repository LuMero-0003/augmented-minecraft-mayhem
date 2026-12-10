package com.mayhem.network;

import com.mayhem.Mayhem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C(마법 해킹): 마법 부여대 칸별로 부여될 인챈트 전체 문구. 칸 수는 최대 3. */
public record EnchantRevealPayload(List<Component> slots) implements CustomPacketPayload {
	public static final Type<EnchantRevealPayload> TYPE = new Type<>(Mayhem.id("enchant_reveal"));
	public static final StreamCodec<RegistryFriendlyByteBuf, EnchantRevealPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.<RegistryFriendlyByteBuf, Component, List<Component>>collection(ArrayList::new,
					ComponentSerialization.TRUSTED_STREAM_CODEC, 3),
			EnchantRevealPayload::slots,
			EnchantRevealPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
