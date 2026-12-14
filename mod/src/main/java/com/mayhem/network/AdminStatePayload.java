package com.mayhem.network;

import com.mayhem.Mayhem;
import com.mayhem.game.ClearSettings;
import com.mayhem.game.GamePhase;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: 관리자 메뉴 표시용 게임 상태·설정. open이면 클라이언트가 메뉴를 연다. 관리자에게만 보낸다. */
public record AdminStatePayload(boolean open, GamePhase phase, boolean battleRoyale, long elapsedTicks, int rounds,
		AdminSettings settings, ClearSettings clear, List<String> players, List<String> presets,
		List<AugmentEntry> augments, StartEffectView startEffects, MatchView match)
		implements CustomPacketPayload {
	/** 시작 효과 설정: mode = StartEffects.Mode 순서, selected·excluded = 효과 id */
	public record StartEffectView(int mode, String selected, List<String> excluded, int count) {
		public static final StreamCodec<ByteBuf, StartEffectView> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, StartEffectView::mode,
				ByteBufCodecs.stringUtf8(64), StartEffectView::selected,
				ByteBufCodecs.<ByteBuf, String, List<String>>collection(ArrayList::new, ByteBufCodecs.stringUtf8(64), 64),
				StartEffectView::excluded,
				ByteBufCodecs.VAR_INT, StartEffectView::count,
				StartEffectView::new);
	}

	/** 경기 부가 설정(MatchSettings): 기본템 아이템 수, 미니맵 */
	public record MatchView(int kitSize, boolean minimap) {
		public static final StreamCodec<ByteBuf, MatchView> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, MatchView::kitSize,
				ByteBufCodecs.BOOL, MatchView::minimap,
				MatchView::new);
	}

	/** 관리자 증강 선택기용: id·등급·시너지 태그. */
	public record AugmentEntry(net.minecraft.resources.Identifier id, com.mayhem.augment.AugmentTier tier, List<String> tags) {
		public static final StreamCodec<ByteBuf, AugmentEntry> CODEC = StreamCodec.composite(
				net.minecraft.resources.Identifier.STREAM_CODEC, AugmentEntry::id,
				ByteBufCodecs.VAR_INT.map(i -> com.mayhem.augment.AugmentTier.values()[
						Math.floorMod(i, com.mayhem.augment.AugmentTier.values().length)], Enum::ordinal), AugmentEntry::tier,
				ByteBufCodecs.<ByteBuf, String, List<String>>collection(ArrayList::new, ByteBufCodecs.stringUtf8(64), 32),
				AugmentEntry::tags,
				AugmentEntry::new);
	}

	public static final Type<AdminStatePayload> TYPE = new Type<>(Mayhem.id("admin_state"));

	public static final StreamCodec<ByteBuf, AdminStatePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, AdminStatePayload::open,
			ByteBufCodecs.VAR_INT.map(i -> GamePhase.values()[i], GamePhase::ordinal), AdminStatePayload::phase,
			ByteBufCodecs.BOOL, AdminStatePayload::battleRoyale,
			ByteBufCodecs.VAR_LONG, AdminStatePayload::elapsedTicks,
			ByteBufCodecs.VAR_INT, AdminStatePayload::rounds,
			AdminSettings.STREAM_CODEC, AdminStatePayload::settings,
			AdminSettings.CLEAR_SETTINGS, AdminStatePayload::clear,
			ByteBufCodecs.<ByteBuf, String, List<String>>collection(ArrayList::new, ByteBufCodecs.stringUtf8(64), 256),
			AdminStatePayload::players,
			ByteBufCodecs.<ByteBuf, String, List<String>>collection(ArrayList::new, ByteBufCodecs.stringUtf8(32), 256),
			AdminStatePayload::presets,
			ByteBufCodecs.<ByteBuf, AugmentEntry, List<AugmentEntry>>collection(ArrayList::new, AugmentEntry.CODEC, 4096),
			AdminStatePayload::augments,
			StartEffectView.CODEC, AdminStatePayload::startEffects,
			MatchView.CODEC, AdminStatePayload::match,
			AdminStatePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
