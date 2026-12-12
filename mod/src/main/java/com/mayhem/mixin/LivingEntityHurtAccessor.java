package com.mayhem.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 무적 시간 동안 비교하는 마지막 피해량(AugmentDamage가 증강 피해 전후로 되돌린다). */
@Mixin(LivingEntity.class)
public interface LivingEntityHurtAccessor {
	@Accessor("lastHurt")
	float mayhem$getLastHurt();

	@Accessor("lastHurt")
	void mayhem$setLastHurt(float value);
}
