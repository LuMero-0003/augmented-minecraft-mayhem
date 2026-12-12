package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mayhem.mining.PlacedOres;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 피스톤이 설치된 광석을 밀면 PlacedOres 기록도 옮긴다(밀어서 기록을 떼어 내는 복사 방지). */
@Mixin(PistonBaseBlock.class)
public abstract class PistonMoveMixin {
	@WrapOperation(method = "moveBlocks", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/piston/PistonStructureResolver;resolve()Z"))
	private boolean mayhem$movePlacedOres(PistonStructureResolver resolver, Operation<Boolean> original,
			Level level, BlockPos pos, Direction direction, boolean extending) {
		boolean resolved = original.call(resolver);
		if (resolved && level instanceof ServerLevel serverLevel) {
			PlacedOres.onPistonMove(serverLevel, resolver.getToPush(), resolver.getToDestroy(),
					extending ? direction : direction.getOpposite());
		}
		return resolved;
	}
}
