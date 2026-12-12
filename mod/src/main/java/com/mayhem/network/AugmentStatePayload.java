package com.mayhem.network;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentTier;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C: 플레이어의 증강 선택 상태(선택권 수, 열린 후보). 클라이언트는 표시만 하고 판정하지 않는다. */
/** battleRoyale: 현재 배틀로얄 모드인지(카드 설명의 배틀로얄 추가 효과 표시용). */
/** netheriteTokens: 네더라이트 등급 선택권 수(일반 선택권보다 먼저 열림). nextIngotCost: 다음 네더라이트 주괴 사용 비용. */
public record AugmentStatePayload(int tokens, int fragments, int rerolls, Optional<OfferView> offer, XpView xp,
		boolean battleRoyale, int netheriteTokens, int nextIngotCost)
		implements CustomPacketPayload {
	public static final Type<AugmentStatePayload> TYPE = new Type<>(Mayhem.id("augment_state"));

	public static final StreamCodec<ByteBuf, AugmentTier> TIER_CODEC =
			ByteBufCodecs.VAR_INT.map(i -> AugmentTier.values()[i], AugmentTier::ordinal);

	public static final StreamCodec<RegistryFriendlyByteBuf, AugmentStatePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, AugmentStatePayload::tokens,
			ByteBufCodecs.VAR_INT, AugmentStatePayload::fragments,
			ByteBufCodecs.VAR_INT, AugmentStatePayload::rerolls,
			ByteBufCodecs.optional(OfferView.CODEC), AugmentStatePayload::offer,
			XpView.CODEC, AugmentStatePayload::xp,
			ByteBufCodecs.BOOL, AugmentStatePayload::battleRoyale,
			ByteBufCodecs.VAR_INT, AugmentStatePayload::netheriteTokens,
			ByteBufCodecs.VAR_INT, AugmentStatePayload::nextIngotCost,
			AugmentStatePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	/** @param levelStart 현재 레벨 시작 누적치, @param nextLevel 다음 레벨 누적치 */
	public record XpView(int level, int xp, int levelStart, int nextLevel) {
		public static final StreamCodec<ByteBuf, XpView> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, XpView::level,
				ByteBufCodecs.VAR_INT, XpView::xp,
				ByteBufCodecs.VAR_INT, XpView::levelStart,
				ByteBufCodecs.VAR_INT, XpView::nextLevel,
				XpView::new);
	}

	/**
	 * @param forfeitValue 포기 시 받는 조각 수(서버 계산)
	 * @param bonusRerolls 이 후보에서 남은 공용 무료 리롤(카드별 무료 1회와 별개)
	 */
	/** @param canReroll false면 리롤 버튼을 숨긴다(에메랄드·묘지 부활) */
	public record OfferView(AugmentTier tier, int forfeitValue, int bonusRerolls, List<SlotView> slots, boolean canReroll) {
		public static final StreamCodec<ByteBuf, OfferView> CODEC = StreamCodec.composite(
				TIER_CODEC, OfferView::tier,
				ByteBufCodecs.VAR_INT, OfferView::forfeitValue,
				ByteBufCodecs.VAR_INT, OfferView::bonusRerolls,
				ByteBufCodecs.<ByteBuf, SlotView, List<SlotView>>collection(ArrayList::new, SlotView.CODEC, 8), OfferView::slots,
				ByteBufCodecs.BOOL, OfferView::canReroll,
				OfferView::new);
	}

	/** @param tags 카드에 표시할 시너지 태그 */
	/** icon: 증강 JSON의 icon(아이템 id). 없으면 카드는 등급 아이콘을 쓴다. */
	/** tier: 이 카드의 등급(신비 3단계로 후보 등급보다 높을 수 있다) */
	public record SlotView(Identifier augment, boolean rerolled, List<String> tags, java.util.Optional<Identifier> icon,
			AugmentTier tier) {
		public static final StreamCodec<ByteBuf, SlotView> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, SlotView::augment,
				ByteBufCodecs.BOOL, SlotView::rerolled,
				ByteBufCodecs.<ByteBuf, String, List<String>>collection(ArrayList::new, ByteBufCodecs.STRING_UTF8, 16),
				SlotView::tags,
				ByteBufCodecs.optional(Identifier.STREAM_CODEC), SlotView::icon,
				TIER_CODEC, SlotView::tier,
				SlotView::new);
	}
}
