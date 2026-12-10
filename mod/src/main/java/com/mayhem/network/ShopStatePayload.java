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
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import com.mayhem.shop.ShopEntry;

/**
 * S2C: 상점 목록과 보유 조각. open=true면 상점 화면을 연다(열기 요청의 응답), false면 열린 화면만 갱신한다.
 *
 * @param running 게임 진행 중(구매 가능) 여부
 */
public record ShopStatePayload(boolean open, boolean running, int fragments, List<Entry> entries)
		implements CustomPacketPayload {
	public static final Type<ShopStatePayload> TYPE = new Type<>(Mayhem.id("shop_state"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ShopStatePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, ShopStatePayload::open,
			ByteBufCodecs.BOOL, ShopStatePayload::running,
			ByteBufCodecs.VAR_INT, ShopStatePayload::fragments,
			Entry.CODEC.apply(ByteBufCodecs.collection(ArrayList::new, 256)), ShopStatePayload::entries,
			ShopStatePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	/**
	 * @param rewardType 보상 종류(화면 아이콘 선택용)
	 * @param icon       ITEM 보상이면 그 아이템, 아니면 빈 스택
	 */
	public record Entry(Identifier id, int cost, Component name, Component reward, ShopEntry.Type rewardType,
			ItemStack icon) {
		public static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, Entry::id,
				ByteBufCodecs.VAR_INT, Entry::cost,
				ComponentSerialization.STREAM_CODEC, Entry::name,
				ComponentSerialization.STREAM_CODEC, Entry::reward,
				ByteBufCodecs.idMapper(i -> ShopEntry.Type.values()[i], ShopEntry.Type::ordinal), Entry::rewardType,
				ItemStack.OPTIONAL_STREAM_CODEC, Entry::icon,
				Entry::new);
	}
}
