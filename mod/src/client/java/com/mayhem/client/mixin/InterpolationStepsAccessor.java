package com.mayhem.client.mixin;

import net.minecraft.world.entity.AbstractInterpolationHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 시간 감속 영역 안 개체의 위치 보간 길이(client/fx/TimeWarpClient) */
@Mixin(AbstractInterpolationHandler.class)
public interface InterpolationStepsAccessor {
	@Accessor("interpolationSteps")
	int mayhem$getInterpolationSteps();

	@Accessor("interpolationSteps")
	void mayhem$setInterpolationSteps(int steps);
}
