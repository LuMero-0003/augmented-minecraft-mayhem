package com.mayhem.pet;

import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.phys.Vec3;

/**
 * 벡스 계약의 공격(2026-12-17). 바닐라 돌진은 느린 배회를 끝까지 마친 뒤 확률로만 시작하고, 대상이 2칸 안이면 아예 하지 않아
 * 적을 앞에 두고도 공격하지 않을 때가 많았다. 대상이 있으면 바로 돌진하고, 맞히면 잠시 물러났다가 다시 돌진한다.
 */
final class VexAttackGoal extends Goal {
	/** 맞힌 뒤 다시 돌진하기까지 */
	static final int RETREAT_TICKS = 20;

	private final Vex vex;
	private int retreat;
	private Vec3 away = Vec3.ZERO;

	VexAttackGoal(Vex vex) {
		this.vex = vex;
		setFlags(EnumSet.of(Goal.Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		LivingEntity target = vex.getTarget();
		return target != null && target.isAlive();
	}

	@Override
	public void start() {
		retreat = 0;
		charge();
	}

	@Override
	public void stop() {
		vex.setIsCharging(false);
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void tick() {
		LivingEntity target = vex.getTarget();
		if (target == null || !(vex.level() instanceof ServerLevel level)) {
			return;
		}
		vex.getLookControl().setLookAt(target, 180F, 20F);
		if (retreat > 0) {
			Vec3 to = target.getEyePosition().add(away);
			vex.getMoveControl().setWantedPosition(to.x, to.y, to.z, 0.5);
			if (--retreat == 0) {
				charge();
			}
			return;
		}
		if (vex.getBoundingBox().inflate(0.2).intersects(target.getBoundingBox())) {
			vex.doHurtTarget(level, target);
			vex.setIsCharging(false);
			double angle = vex.getRandom().nextDouble() * Math.PI * 2;
			away = new Vec3(Math.cos(angle) * 3, 1.5, Math.sin(angle) * 3);
			retreat = RETREAT_TICKS;
			return;
		}
		Vec3 to = target.getBoundingBox().getCenter().subtract(0, vex.getBbHeight() / 2, 0);
		vex.getMoveControl().setWantedPosition(to.x, to.y, to.z, 1);
	}

	private void charge() {
		vex.setIsCharging(true);
		vex.playSound(SoundEvents.VEX_CHARGE, 1F, 1F);
	}
}
