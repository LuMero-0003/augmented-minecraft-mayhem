package com.mayhem.mixin;

import com.mayhem.race.Races;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 거미 다리: 거미줄에 걸리지 않는다(양쪽 사이드, 동기화 속성). */
@Mixin(Entity.class)
public abstract class EntityWebMixin {
	@Inject(method = "makeStuckInBlock", at = @At("HEAD"), cancellable = true)
	private void mayhem$webImmune(BlockState state, Vec3 multiplier, CallbackInfo ci) {
		if (Races.ignoresWeb((Entity) (Object) this, state)) {
			ci.cancel();
		}
	}
}
