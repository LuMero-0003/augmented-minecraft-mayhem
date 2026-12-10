package com.mayhem.network;

import com.mayhem.Mayhem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** S2C: 액티브 증강 슬롯(최대 3)과 쿨다운. 획득·사용·접속 시 보낸다. 남은 쿨다운은 받은 시점 기준 tick. */
public record ActiveStatePayload(List<Slot> slots) implements CustomPacketPayload {
	public static final Type<ActiveStatePayload> TYPE = new Type<>(Mayhem.id("active_state"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ActiveStatePayload> CODEC = StreamCodec.composite(
			Slot.CODEC.apply(ByteBufCodecs.collection(ArrayList::new, 8)), ActiveStatePayload::slots,
			ActiveStatePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	public record Slot(Identifier augment, ItemStack icon, int cooldown, int remaining) {
		public static final StreamCodec<RegistryFriendlyByteBuf, Slot> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, Slot::augment,
				ItemStack.OPTIONAL_STREAM_CODEC, Slot::icon,
				ByteBufCodecs.VAR_INT, Slot::cooldown,
				ByteBufCodecs.VAR_INT, Slot::remaining,
				Slot::new);
	}
}
