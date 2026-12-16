package com.mayhem.mixin;

import com.mayhem.combat.Hunter;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** 박제사: 드래곤 경험치는 dropExperience가 아니라 쓰러지는 연출 중에 직접 나온다. */
@Mixin(EnderDragon.class)
public abstract class EnderDragonXpMixin {
	@ModifyArg(method = "tickDeath", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/ExperienceOrb;award(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;I)V"))
	private int mayhem$doubleExperience(int amount) {
		return Hunter.dragonExperience((EnderDragon) (Object) this, amount);
	}
}
