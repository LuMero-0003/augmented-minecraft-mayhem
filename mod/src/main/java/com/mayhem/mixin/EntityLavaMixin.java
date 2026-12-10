package com.mayhem.mixin;

import com.mayhem.mobility.LavaSwim;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 용암 수영(LavaSwim): 용암에 닿아도 불붙지 않고 용암 피해를 받지 않는다. */
@Mixin(Entity.class)
public abstract class EntityLavaMixin {
	@Inject(method = {"lavaHurt", "lavaIgnite"}, at = @At("HEAD"), cancellable = true)
	private void mayhem$lavaImmune(CallbackInfo ci) {
		if (LavaSwim.has((Entity) (Object) this)) {
			ci.cancel();
		}
	}
}
