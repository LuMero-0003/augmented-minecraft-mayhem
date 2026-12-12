package com.mayhem.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 시간 감속(combat/TimeWarp): 건너뛴 tick의 상태 효과, 느려진 플레이어의 공격 쿨다운·아이템 사용 시간 */
@Mixin(LivingEntity.class)
public interface LivingEntityTimeAccessor {
	@Invoker("tickEffects")
	void mayhem$tickEffects();

	@Accessor("attackStrengthTicker")
	int mayhem$getAttackStrengthTicker();

	@Accessor("attackStrengthTicker")
	void mayhem$setAttackStrengthTicker(int value);

	@Accessor("useItemRemaining")
	int mayhem$getUseItemRemaining();

	@Accessor("useItemRemaining")
	void mayhem$setUseItemRemaining(int value);
}
