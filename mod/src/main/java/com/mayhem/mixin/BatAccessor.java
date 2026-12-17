package com.mayhem.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ambient.Bat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Bat.class)
public interface BatAccessor {
	@Accessor("targetPosition")
	void mayhem$setTargetPosition(BlockPos position);
}
