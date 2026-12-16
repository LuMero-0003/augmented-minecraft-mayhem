package com.mayhem.augment;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;

/**
 * 조건부 효과(scaled_attribute의 source, mob_effect의 when)가 함께 쓰는 상태 판정. 서버 전용.
 * <ul>
 * <li>night / day: 낮밤이 있는 차원(하늘빛·고정 시간 없음)에서만. 네더·엔드는 둘 다 아님</li>
 * <li>dark: 머리 위치 밝기(블록·하늘빛 중 큰 값, 하늘빛은 시간 반영) {@link #DARK_LIGHT} 이하</li>
 * <li>in_combat / out_of_combat: {@link CombatTracker}</li>
 * <li>alone: 반경({@link #ALONE_RADIUS} - wanderer_radius_cut) 안에 다른 생존 플레이어가 없음.
 * wanderer_unlimited가 있으면 반경을 보지 않고 "플레이어와 전투 중이 아님"</li>
 * <li>drawback: 종족 증강 단점이 켜져 있음(종족 시너지 4단계가 없음)</li>
 * <li>in_water / out_of_water: 물에 닿아 있음(용암 수영이면 용암도 물, mixin/EntityLavaMixin)</li>
 * </ul>
 */
public final class Conditions {
	public static final int DARK_LIGHT = 7;
	public static final double ALONE_RADIUS = 100;
	/** 불굴 2(2026-12-14): 체력 30% 이하 */
	public static final float LOW_HEALTH_RATIO = 0.3F;
	/** 외톨이 늑대(2026-12-14): 이 반경 안에 다른 플레이어가 없음(방랑자 반경 감소와 무관) */
	public static final double SOLO_RADIUS = 32;

	private Conditions() {
	}

	public enum When implements StringRepresentable {
		ALWAYS, IN_COMBAT, OUT_OF_COMBAT, NIGHT, DAY, DARK, NIGHT_OR_DARK, ALONE, DRAWBACK, IN_WATER, OUT_OF_WATER, NEAR_LEAVES, MORNING, LOW_HEALTH, SOLO, ON_SOIL,
		OUTSIDE_BORDER;

		public static final Codec<When> CODEC = StringRepresentable.fromEnum(When::values);

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public boolean test(ServerPlayer player) {
			return switch (this) {
				case ALWAYS -> true;
				case IN_COMBAT -> CombatTracker.inCombat(player);
				case OUT_OF_COMBAT -> !CombatTracker.inCombat(player);
				case NIGHT -> night(player);
				case DAY -> day(player);
				case DARK -> dark(player);
				case NIGHT_OR_DARK -> night(player) || dark(player);
				case ALONE -> alone(player);
				case DRAWBACK -> ModAttributes.drawback(player);
				case IN_WATER -> player.isInWater();
				case OUT_OF_WATER -> !player.isInWater();
				case NEAR_LEAVES -> nearLeaves(player);
				case MORNING -> morning(player);
				case LOW_HEALTH -> player.getHealth() <= player.getMaxHealth() * LOW_HEALTH_RATIO;
				case SOLO -> solo(player);
				case ON_SOIL -> onSoil(player);
				case OUTSIDE_BORDER -> outsideBorder(player);
			};
		}
	}

	private static boolean hasDayCycle(ServerLevel level) {
		return level.dimensionType().hasSkyLight() && !level.dimensionType().hasFixedTime();
	}

	/** 숲의 정령: 반경 3칸 안에 나뭇잎이 있음 */
	public static boolean nearLeaves(ServerPlayer player) {
		return net.minecraft.core.BlockPos.betweenClosedStream(player.blockPosition().offset(-3, -2, -3),
				player.blockPosition().offset(3, 4, 3)).anyMatch(p -> player.level().getBlockState(p)
						.is(net.minecraft.tags.BlockTags.LEAVES));
	}

	public static boolean night(ServerPlayer player) {
		return hasDayCycle(player.level()) && player.level().isDarkOutside();
	}

	/** 아침: 하루 시간 0~6000(해 뜰 녘~정오), 미라클 모닝 */
	public static boolean morning(ServerPlayer player) {
		return hasDayCycle(player.level()) && Math.floorMod(player.level().getOverworldClockTime(), 24000L) < 6000L;
	}

	public static boolean day(ServerPlayer player) {
		return hasDayCycle(player.level()) && player.level().isBrightOutside();
	}

	public static boolean dark(ServerPlayer player) {
		return player.level().getMaxLocalRawBrightness(net.minecraft.core.BlockPos.containing(player.getEyePosition()))
				<= DARK_LIGHT;
	}

	/** 흙·풀·경작지 위(2026-12-14, 비옥한 대지): 발밑 블록이 #minecraft:substrate_overworld(흙·잔디·이끼·진흙) 또는 경작지 */
	public static boolean onSoil(ServerPlayer player) {
		if (!player.onGround()) {
			return false;
		}
		var below = player.level().getBlockState(player.getBlockPosBelowThatAffectsMyMovement());
		return below.is(net.minecraft.tags.BlockTags.SUBSTRATE_OVERWORLD) || below.is(net.minecraft.world.level.block.Blocks.FARMLAND);
	}

	/** 배틀로얄 자기장 밖(2026-12-14, 자기장 산책자) */
	public static boolean outsideBorder(ServerPlayer player) {
		var state = com.mayhem.game.GameState.get(player.level().getServer());
		return state.battleRoyale() && player.level() == player.level().getServer().overworld()
				&& player.level().getWorldBorder().getDistanceToBorder(player) < 0;
	}

	public static boolean solo(ServerPlayer player) {
		for (ServerPlayer other : player.level().players()) {
			if (other != player && other.isAlive() && !other.isSpectator() && other.distanceToSqr(player) <= SOLO_RADIUS * SOLO_RADIUS) {
				return false;
			}
		}
		return true;
	}

	public static boolean alone(ServerPlayer player) {
		if (ModAttributes.value(player, ModAttributes.WANDERER_UNLIMITED) > 0) {
			return !CombatTracker.inPlayerCombat(player);
		}
		double radius = Math.max(0, ALONE_RADIUS - ModAttributes.value(player, ModAttributes.WANDERER_RADIUS_CUT));
		double radiusSq = radius * radius;
		for (ServerPlayer other : player.level().players()) {
			if (other != player && other.isAlive() && !other.isSpectator() && other.distanceToSqr(player) <= radiusSq) {
				return false;
			}
		}
		return true;
	}
}
