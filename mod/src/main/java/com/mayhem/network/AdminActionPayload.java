package com.mayhem.network;

import com.mayhem.Mayhem;
import io.netty.buffer.ByteBuf;
import com.mayhem.game.ClearSettings;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S: 관리자 메뉴 요청. 서버가 권한(게임마스터)·단계·범위를 검증하고, 실패하면 무시하고 로그만 남긴다.
 *
 * @param value    SET_BATTLE_ROYALE(0/1), GIVE_TOKENS/GIVE_XP(양)
 * @param target   플레이어 대상 동작의 플레이어 이름, SAVE_PRESET/LOAD_PRESET의 프리셋 이름
 * @param settings APPLY_SETTINGS일 때만
 * @param clear    SET_CLEAR일 때만(대기실에서만 적용)
 */
public record AdminActionPayload(Action action, int value, String target, Optional<AdminSettings> settings,
		Optional<ClearSettings> clear, Optional<Identifier> augment) implements CustomPacketPayload {
	public static final Type<AdminActionPayload> TYPE = new Type<>(Mayhem.id("admin_action"));

	public static final StreamCodec<ByteBuf, AdminActionPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT.map(i -> Action.values()[Math.floorMod(i, Action.values().length)], Action::ordinal),
			AdminActionPayload::action,
			ByteBufCodecs.VAR_INT, AdminActionPayload::value,
			ByteBufCodecs.stringUtf8(64), AdminActionPayload::target,
			ByteBufCodecs.optional(AdminSettings.STREAM_CODEC), AdminActionPayload::settings,
			ByteBufCodecs.optional(AdminSettings.CLEAR_SETTINGS), AdminActionPayload::clear,
			ByteBufCodecs.optional(Identifier.STREAM_CODEC), AdminActionPayload::augment,
			AdminActionPayload::new);

	public AdminActionPayload(Action action, int value, String target, Optional<AdminSettings> settings,
			Optional<ClearSettings> clear) {
		this(action, value, target, settings, clear, Optional.empty());
	}

	public enum Action {
		REQUEST_STATE,
		APPLY_SETTINGS,
		SET_BATTLE_ROYALE,
		START,
		RESET,
		GIVE_TOKENS,
		GIVE_XP,
		CLEAR_PLAYER,
		GIVE_FRAGMENTS,
		SET_CLEAR,
		SAVE_PRESET,
		LOAD_PRESET,
		/** G4 디버그: target 플레이어에게 augment 지급(value = 개수) */
		GIVE_AUGMENT,
		/** G4 디버그: target 플레이어에게서 augment 제거(value = 개수) */
		REMOVE_AUGMENT,
		/** G4 디버그: target 플레이어에게 value(AugmentTier 순서) 등급 후보 강제 제시 */
		FORCE_OFFER,
		/** G4 디버그: 접속자 전원 스킬 쿨다운 초기화 */
		RESET_COOLDOWNS,
		BR_NEXT_SHRINK,
		BR_END_PEACE,
		/** 시작 효과 방식(value = StartEffects.Mode 순서), 대기실에서만 */
		START_EFFECT_MODE,
		/** 시작 효과 선택(target = 효과 id) */
		START_EFFECT_SELECT,
		/** 시작 효과 무작위 제외 켜기/끄기(target = 효과 id) */
		START_EFFECT_EXCLUDE,
		MONSTER_DRAFT,
		MONSTER_RESET,
		/** 시작 효과 동시 개수(value 1~3), 대기실에서만 */
		START_EFFECT_COUNT,
		/** 미니맵 켜기/끄기(value 0/1) */
		SET_MINIMAP,
		/** 배틀로얄 첫 자기장 중앙 = 관리자 현재 위치(대기실에서만) */
		BR_SET_CENTER,
		/** 배틀로얄 기본템 = 관리자 인벤토리(value 1) / 비우기(value 0), 대기실에서만 */
		BR_KIT
	}

	public static AdminActionPayload of(Action action) {
		return new AdminActionPayload(action, 0, "", Optional.empty(), Optional.empty());
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
