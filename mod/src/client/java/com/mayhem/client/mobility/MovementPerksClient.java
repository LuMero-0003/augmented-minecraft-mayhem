package com.mayhem.client.mobility;

import com.mayhem.augment.ModAttributes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * 클라이언트가 계산하는 이동 증강(2026-12-13, 동기화 속성).
 * <ul>
 * <li>곡예사 {@code mayhem:acrobat}(tick당 증가율): 공중에서 이동 키를 누르고 있으면 수평 속도가 계속 커진다(최대 {@link #ACROBAT_MAX}).
 * 땅·물·사다리·비행·겉날개·탑승 중에는 없음, 착지하면 바닐라 마찰로 초기화.</li>
 * <li>높이뛰기 {@code mayhem:crouch_leap}(최대 높이 배율): 땅에서 웅크리고 있으면 {@link #LEAP_CHARGE_TICKS}에 걸쳐 충전되고,
 * 다음 점프의 높이가 최대 그 배율이 된다(속도 = √높이 배율). 웅크리기를 풀어도 {@link #LEAP_KEEP_TICKS} 동안 유지.
 * 늘어난 높이만큼의 낙하 보호는 증강 JSON의 바닐라 {@code safe_fall_distance}로 준다.</li>
 * </ul>
 */
public final class MovementPerksClient {
	public static final double ACROBAT_MAX = 1.2;
	public static final int LEAP_CHARGE_TICKS = 30;
	public static final int LEAP_KEEP_TICKS = 10;

	private static float charge;
	private static int keep;

	private MovementPerksClient() {
	}

	public static void tick(Minecraft client) {
		LocalPlayer player = client.player;
		if (player == null || !player.isAlive()) {
			charge = 0;
			return;
		}
		acrobat(player);
		double leap = ModAttributes.value(player, ModAttributes.CROUCH_LEAP);
		if (leap <= 1) {
			charge = 0;
			return;
		}
		if (player.isShiftKeyDown() && player.onGround()) {
			charge = Math.min(1F, charge + 1F / LEAP_CHARGE_TICKS);
			keep = LEAP_KEEP_TICKS;
			if (charge >= 1F && player.tickCount % 4 == 0) {
				player.level().addParticle(net.minecraft.core.particles.ParticleTypes.CLOUD, player.getX(), player.getY() + 0.1,
						player.getZ(), 0, 0.02, 0);
			}
		} else if (!player.isShiftKeyDown() && --keep <= 0) {
			charge = 0;
		}
	}

	private static void acrobat(LocalPlayer player) {
		double rate = ModAttributes.value(player, ModAttributes.ACROBAT);
		if (rate <= 0 || player.onGround() || player.isInWater() || player.isInLava() || player.onClimbable()
				|| player.getAbilities().flying || player.isFallFlying() || player.isPassenger()
				|| (player.zza == 0 && player.xxa == 0)) {
			return;
		}
		Vec3 motion = player.getDeltaMovement();
		double horizontal = motion.horizontalDistance();
		if (horizontal < 0.05 || horizontal >= ACROBAT_MAX) {
			return;
		}
		double scale = Math.min(ACROBAT_MAX, horizontal * (1 + rate)) / horizontal;
		player.setDeltaMovement(motion.x * scale, motion.y, motion.z * scale);
	}

	/** LocalPlayerJumpMixin: 점프할 때 속도 배율(충전을 쓴다) */
	public static float consumeJumpScale(LocalPlayer player) {
		double leap = ModAttributes.value(player, ModAttributes.CROUCH_LEAP);
		if (leap <= 1 || charge <= 0) {
			return 1F;
		}
		float scale = (float) Math.sqrt(1 + (leap - 1) * charge);
		charge = 0;
		keep = 0;
		return scale;
	}

	public static void reset() {
		charge = 0;
		keep = 0;
	}
}
