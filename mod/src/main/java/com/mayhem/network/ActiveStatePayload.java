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

/**
 * S2C: 액티브 슬롯 3칸(무한의 건틀릿이 있으면 4칸, 위치 고정, 빈 칸은 {@link Slot#EMPTY})과 보관함(슬롯 밖 액티브 증강), 쿨다운.
 * 획득·사용·교체·접속 시 보낸다. 남은 쿨다운은 받은 시점 기준 tick. combat = 지금 전투 중(교체 불가 표시용).
 */
public record ActiveStatePayload(List<Slot> slots, List<Slot> storage, boolean combat) implements CustomPacketPayload {
	public static final Type<ActiveStatePayload> TYPE = new Type<>(Mayhem.id("active_state"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ActiveStatePayload> CODEC = StreamCodec.composite(
			Slot.CODEC.apply(ByteBufCodecs.collection(ArrayList::new, com.mayhem.skill.SkillService.MAX_ACTIVE_SLOTS)), ActiveStatePayload::slots,
			Slot.CODEC.apply(ByteBufCodecs.collection(ArrayList::new, 256)), ActiveStatePayload::storage,
			ByteBufCodecs.BOOL, ActiveStatePayload::combat,
			ActiveStatePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	/** 슬롯이 하나라도 차 있거나 보관함에 액티브가 있으면 true */
	public boolean hasAny() {
		return !storage.isEmpty() || slots.stream().anyMatch(slot -> !slot.isEmpty());
	}

	public record Slot(Identifier augment, ItemStack icon, int cooldown, int remaining) {
		/** 빈 슬롯 표시 */
		public static final Slot EMPTY = new Slot(Mayhem.id("empty"), ItemStack.EMPTY, 0, 0);

		public static final StreamCodec<RegistryFriendlyByteBuf, Slot> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, Slot::augment,
				ItemStack.OPTIONAL_STREAM_CODEC, Slot::icon,
				ByteBufCodecs.VAR_INT, Slot::cooldown,
				ByteBufCodecs.VAR_INT, Slot::remaining,
				Slot::new);

		public boolean isEmpty() {
			return augment.equals(EMPTY.augment);
		}
	}
}
