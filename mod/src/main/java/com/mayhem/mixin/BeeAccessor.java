package com.mayhem.mixin;

import net.minecraft.world.entity.animal.bee.Bee;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 벌의 군주: 소환한 벌은 쏘아도 침을 잃지 않는다(skill/MoreSkills). */
@Mixin(Bee.class)
public interface BeeAccessor {
	@Invoker("setHasStung")
	void mayhem$setHasStung(boolean stung);
}