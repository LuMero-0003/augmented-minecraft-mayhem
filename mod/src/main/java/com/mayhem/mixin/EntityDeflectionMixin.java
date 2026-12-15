package com.mayhem.mixin;

import com.mayhem.skill.DefenseSkills;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 칼날 방어: 앞쪽에서 맞은 투사체를 되돌려 보낸다. */
@Mixin(Entity.class)
public abstract class EntityDeflectionMixin {
	@Inject(method = "deflection", at = @At("HEAD"), cancellable = true)
	private void mayhem$bladeWard(Projectile projectile, CallbackInfoReturnable<ProjectileDeflection> cir) {
		if ((Object) this instanceof ServerPlayer player && DefenseSkills.wards(player, projectile)) {
			cir.setReturnValue(DefenseSkills.returnToSender(player));
		}
	}
}
