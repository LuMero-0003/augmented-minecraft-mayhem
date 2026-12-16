package com.mayhem.combat;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.cubemob.MagmaCube;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * 불사조 알({@link Phoenix}). 바닐라 마그마 큐브 모습(렌더러도 바닐라)을 빌리되 움직이거나 공격·분열하지 않고,
 * 전리품·경험치를 떨구지 않는다. 체력·방어력은 소환할 때 정한다.
 */
public class PhoenixEgg extends MagmaCube {
	public PhoenixEgg(EntityType<? extends MagmaCube> type, Level level) {
		super(type, level);
		setNoAi(true);
	}

	@Override
	protected void addBehaviourGoals() {
	}

	@Override
	protected void addTargetingGoals() {
	}

	@Override
	protected boolean canDealDamage() {
		return false;
	}

	@Override
	public void playerTouch(Player player) {
	}

	@Override
	protected boolean shouldDropLoot(ServerLevel level) {
		return false;
	}

	@Override
	protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
	}

	@Override
	protected int getBaseExperienceReward(ServerLevel level) {
		return 0;
	}

	/** 포탈로 다른 차원에 가면 주인과 떨어진다 */
	@Override
	public boolean canUsePortal(boolean ignorePassenger) {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}
}
