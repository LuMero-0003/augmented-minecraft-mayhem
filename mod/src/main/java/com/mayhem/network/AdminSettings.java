package com.mayhem.network;

import com.mayhem.augment.FragmentRules;
import com.mayhem.augment.TierWeights;
import com.mayhem.augment.XpRules;
import com.mayhem.game.BattleRoyaleSettings;
import com.mayhem.game.ClearCondition;
import com.mayhem.game.ClearSettings;
import com.mayhem.game.GameState;
import com.mayhem.monster.MonsterRules;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

/**
 * 관리자 메뉴 수치 설정 묶음. 전송은 원시 값, 범위 검증은 서버가 각 Codec으로 한다.
 * 등급·경험치·몬스터는 진행 중에도 바뀌고, 배틀로얄 규칙은 대기실에서만 반영된다.
 */
public record AdminSettings(TierWeights tierWeights, XpRules xpRules, MonsterRules monsterRules,
		BattleRoyaleSettings battleRoyale, FragmentRules fragmentRules) {
	private static final StreamCodec<ByteBuf, TierWeights> TIER_WEIGHTS = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, TierWeights::iron,
			ByteBufCodecs.VAR_INT, TierWeights::gold,
			ByteBufCodecs.VAR_INT, TierWeights::diamond,
			TierWeights::new);

	private record XpBase(int hostileKill, int oreMined, int advancement, int levelBase, int levelStep, int chestOpened) {
	}

	private static final StreamCodec<ByteBuf, XpBase> XP_BASE = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, XpBase::hostileKill,
			ByteBufCodecs.VAR_INT, XpBase::oreMined,
			ByteBufCodecs.VAR_INT, XpBase::advancement,
			ByteBufCodecs.VAR_INT, XpBase::levelBase,
			ByteBufCodecs.VAR_INT, XpBase::levelStep,
			ByteBufCodecs.VAR_INT, XpBase::chestOpened,
			XpBase::new);

	private static final StreamCodec<ByteBuf, XpRules> XP_RULES = StreamCodec.composite(
			XP_BASE, r -> new XpBase(r.hostileKill(), r.oreMined(), r.advancement(), r.levelBase(), r.levelStep(), r.chestOpened()),
			ByteBufCodecs.VAR_INT, XpRules::passiveKill,
			ByteBufCodecs.VAR_INT, XpRules::advancementChallenge,
			ByteBufCodecs.VAR_INT, XpRules::startTokens,
			ByteBufCodecs.VAR_INT, XpRules::multiplierPercent,
			(b, passive, challenge, start, multiplier) -> new XpRules(b.hostileKill(), b.oreMined(), b.advancement(),
					b.levelBase(), b.levelStep(), b.chestOpened(), passive, challenge, start, multiplier));

	private static final StreamCodec<ByteBuf, MonsterRules> MONSTER_RULES = StreamCodec.composite(
			ByteBufCodecs.BOOL, MonsterRules::enabled,
			ByteBufCodecs.VAR_INT, MonsterRules::ticksPerThreat,
			ByteBufCodecs.VAR_INT, MonsterRules::maxAugments,
			ByteBufCodecs.FLOAT, MonsterRules::chancePerRoll,
			ByteBufCodecs.VAR_INT, MonsterRules::xpPerAugment,
			ByteBufCodecs.FLOAT, MonsterRules::fragmentChancePerAugment,
			ByteBufCodecs.FLOAT, MonsterRules::threatPerAugment,
			MonsterRules::new);

	private static final StreamCodec<ByteBuf, FragmentRules> FRAGMENT_RULES = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, FragmentRules::iron,
			ByteBufCodecs.VAR_INT, FragmentRules::gold,
			ByteBufCodecs.VAR_INT, FragmentRules::diamond,
			FragmentRules::new);

	private record BrBorder(int lives, int borderStart, int borderEnd, int phases, int waitSeconds, int shrinkSeconds) {
	}

	private record BrRules(int peaceSeconds, float damagePerBlock, int killXp, int phaseXp, int respawnInvulnSeconds,
			boolean blockDimensions, com.mayhem.game.RosterVisibility rosterVisibility) {
	}

	private static final StreamCodec<ByteBuf, BrBorder> BR_BORDER = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, BrBorder::lives,
			ByteBufCodecs.VAR_INT, BrBorder::borderStart,
			ByteBufCodecs.VAR_INT, BrBorder::borderEnd,
			ByteBufCodecs.VAR_INT, BrBorder::phases,
			ByteBufCodecs.VAR_INT, BrBorder::waitSeconds,
			ByteBufCodecs.VAR_INT, BrBorder::shrinkSeconds,
			BrBorder::new);

	private static final StreamCodec<ByteBuf, BrRules> BR_RULES = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, BrRules::peaceSeconds,
			ByteBufCodecs.FLOAT, BrRules::damagePerBlock,
			ByteBufCodecs.VAR_INT, BrRules::killXp,
			ByteBufCodecs.VAR_INT, BrRules::phaseXp,
			ByteBufCodecs.VAR_INT, BrRules::respawnInvulnSeconds,
			ByteBufCodecs.BOOL, BrRules::blockDimensions,
			com.mayhem.game.RosterVisibility.STREAM_CODEC, BrRules::rosterVisibility,
			BrRules::new);

	private static final StreamCodec<ByteBuf, BattleRoyaleSettings> BATTLE_ROYALE = StreamCodec.composite(
			BR_BORDER, s -> new BrBorder(s.lives(), s.borderStart(), s.borderEnd(), s.phases(), s.waitSeconds(),
					s.shrinkSeconds()),
			BR_RULES, s -> new BrRules(s.peaceSeconds(), s.damagePerBlock(), s.killXp(), s.phaseXp(),
					s.respawnInvulnSeconds(), s.blockDimensions(), s.rosterVisibility()),
			(b, r) -> new BattleRoyaleSettings(b.lives(), b.borderStart(), b.borderEnd(), b.phases(), b.waitSeconds(),
					b.shrinkSeconds(), r.peaceSeconds(), r.damagePerBlock(), r.killXp(), r.phaseXp(),
					r.respawnInvulnSeconds(), r.blockDimensions(), r.rosterVisibility()));

	public static final StreamCodec<ByteBuf, AdminSettings> STREAM_CODEC = StreamCodec.composite(
			TIER_WEIGHTS, AdminSettings::tierWeights,
			XP_RULES, AdminSettings::xpRules,
			MONSTER_RULES, AdminSettings::monsterRules,
			BATTLE_ROYALE, AdminSettings::battleRoyale,
			FRAGMENT_RULES, AdminSettings::fragmentRules,
			AdminSettings::new);

	private static final StreamCodec<ByteBuf, ClearCondition> CLEAR_CONDITION = StreamCodec.composite(
			ByteBufCodecs.VAR_INT.map(i -> ClearCondition.Type.values()[Math.floorMod(i, ClearCondition.Type.values().length)],
					ClearCondition.Type::ordinal), ClearCondition::type,
			Identifier.STREAM_CODEC, ClearCondition::target,
			ByteBufCodecs.VAR_INT, ClearCondition::count,
			ClearCondition::new);

	/** 클리어 규칙 전송용. 범위·대상 존재 여부는 서버가 ClearSettings.isValid로 검사한다. */
	public static final StreamCodec<ByteBuf, ClearSettings> CLEAR_SETTINGS = StreamCodec.composite(
			ByteBufCodecs.VAR_INT.map(i -> ClearSettings.Mode.values()[Math.floorMod(i, ClearSettings.Mode.values().length)],
					ClearSettings.Mode::ordinal), ClearSettings::mode,
			ByteBufCodecs.BOOL, ClearSettings::endOnFirstWinner,
			ByteBufCodecs.BOOL, ClearSettings::pvp,
			CLEAR_CONDITION.apply(ByteBufCodecs.list(ClearSettings.MAX_CONDITIONS)), ClearSettings::conditions,
			ClearSettings::new);

	public static AdminSettings of(GameState state) {
		return new AdminSettings(state.tierWeights(), state.xpRules(), state.monsterRules(),
				state.battleRoyaleSettings(), state.fragmentRules());
	}

	/** 저장 Codec의 범위 검사를 그대로 적용한다. 등급 가중치는 합이 0이면 거부. */
	public boolean isValid() {
		return valid(TierWeights.CODEC, tierWeights) && valid(XpRules.CODEC, xpRules)
				&& valid(MonsterRules.CODEC, monsterRules) && valid(FragmentRules.CODEC, fragmentRules)
				&& tierWeights.iron() + tierWeights.gold() + tierWeights.diamond() > 0
				&& Float.isFinite(monsterRules.chancePerRoll()) && Float.isFinite(monsterRules.fragmentChancePerAugment())
				&& Float.isFinite(monsterRules.threatPerAugment()) && battleRoyale.isValid();
	}

	private static <T> boolean valid(Codec<T> codec, T value) {
		return codec.encodeStart(JsonOps.INSTANCE, value).flatMap(json -> codec.parse(JsonOps.INSTANCE, json)).isSuccess();
	}
}
