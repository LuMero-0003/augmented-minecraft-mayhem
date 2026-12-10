package com.mayhem.skill;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/** 서버에서 실행되는 스킬 1종. 액티브·조건형 패시브가 같은 스킬을 쓸 수 있다. */
@FunctionalInterface
public interface Skill {
	/**
	 * @return 실제로 발동했으면 true(쿨다운을 건다). 대상이 없어 의미가 없으면 false.
	 */
	boolean run(Context context);

	/**
	 * @param power  JSON의 power(세기 배율)
	 * @param target 사건의 상대(피격·처치 대상, 공격자). 없으면 null
	 * @param amount 사건의 피해량(HIT·HURT). 없으면 0
	 * @param source 사건의 피해 원인(HIT·HURT·LOW_HEALTH). 없으면 null
	 * @param pos    캔 블록 위치(MINE). 없으면 null
	 * @param item   트리거 JSON의 item 인자. 없으면 null
	 */
	record Context(ServerPlayer player, float power, @Nullable LivingEntity target, float amount,
			@Nullable DamageSource source, @Nullable BlockPos pos, @Nullable Identifier item) {
		public Context(ServerPlayer player, float power, @Nullable LivingEntity target, float amount) {
			this(player, power, target, amount, null, null, null);
		}
	}
}
