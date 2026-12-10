package com.mayhem.network;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentTier;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C: 모든 플레이어의 증강 레벨·보유 증강·시너지 현황(서버 계산 결과, 표시 전용). */
/** battleRoyale: 현재 배틀로얄 모드인지(설명의 배틀로얄 추가 효과·시너지 단계 표시용). */
public record AugmentRosterPayload(List<Entry> players, boolean battleRoyale) implements CustomPacketPayload {
	public AugmentRosterPayload(List<Entry> players) {
		this(players, false);
	}

	public static final Type<AugmentRosterPayload> TYPE = new Type<>(Mayhem.id("augment_roster"));

	public static final StreamCodec<RegistryFriendlyByteBuf, AugmentRosterPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.<ByteBuf, Entry, List<Entry>>collection(ArrayList::new, Entry.CODEC, 256),
			AugmentRosterPayload::players,
			ByteBufCodecs.BOOL, AugmentRosterPayload::battleRoyale,
			AugmentRosterPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	/** @param visibility 이 항목에 적용된 공개 범위(서버가 이미 숨길 정보를 빼고 보낸다) */
	public record Entry(String name, com.mayhem.game.RosterVisibility visibility, AugmentStatePayload.XpView xp,
			List<Owned> owned, List<Synergy> synergies) {
		public static final StreamCodec<ByteBuf, Entry> CODEC = StreamCodec.composite(
				ByteBufCodecs.stringUtf8(64), Entry::name,
				com.mayhem.game.RosterVisibility.STREAM_CODEC, Entry::visibility,
				AugmentStatePayload.XpView.CODEC, Entry::xp,
				ByteBufCodecs.<ByteBuf, Owned, List<Owned>>collection(ArrayList::new, Owned.CODEC, 1024), Entry::owned,
				ByteBufCodecs.<ByteBuf, Synergy, List<Synergy>>collection(ArrayList::new, Synergy.CODEC, 256),
				Entry::synergies,
				Entry::new);
	}

	/** icon: 증강 JSON의 icon(아이템 id) */
	public record Owned(Identifier augment, AugmentTier tier, int stacks, java.util.Optional<Identifier> icon) {
		public static final StreamCodec<ByteBuf, Owned> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, Owned::augment,
				AugmentStatePayload.TIER_CODEC, Owned::tier,
				ByteBufCodecs.VAR_INT, Owned::stacks,
				ByteBufCodecs.optional(Identifier.STREAM_CODEC), Owned::icon,
				Owned::new);
	}

	/**
	 * @param count 보유한 해당 태그 증강 수
	 * @param steps 단계별 필요 수·적용 여부·모드(누적 적용)
	 */
	public record Synergy(Identifier synergy, int count, List<Step> steps) {
		public static final StreamCodec<ByteBuf, Synergy> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, Synergy::synergy,
				ByteBufCodecs.VAR_INT, Synergy::count,
				ByteBufCodecs.<ByteBuf, Step, List<Step>>collection(ArrayList::new, Step.CODEC, 16), Synergy::steps,
				Synergy::new);

		public boolean anyActive() {
			return steps.stream().anyMatch(Step::active);
		}
	}

	/** @param mode 0 any / 1 survival / 2 battle_royale (AugmentDefinition.Mode 순서) */
	public record Step(int count, boolean active, int mode) {
		public static final StreamCodec<ByteBuf, Step> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Step::count,
				ByteBufCodecs.BOOL, Step::active,
				ByteBufCodecs.VAR_INT, Step::mode,
				Step::new);
	}
}
