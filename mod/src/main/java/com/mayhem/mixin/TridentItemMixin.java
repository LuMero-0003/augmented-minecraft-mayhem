package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mayhem.wild.Sailor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.TridentItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 삼지창 던지기: 당기는 시간(양쪽 사이드, 삼지창 달인)과 던진 직후의 속도·피해·투사체 효과(서버). */
@Mixin(TridentItem.class)
public abstract class TridentItemMixin {
	@ModifyExpressionValue(method = "releaseUsing", at = @At(value = "CONSTANT", args = "intValue=10"))
	private int mayhem$charge(int ticks, @Local(argsOnly = true) LivingEntity entity) {
		return Sailor.chargeTicks(entity, ticks);
	}

	@ModifyExpressionValue(method = "releaseUsing", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/projectile/Projectile;spawnProjectileFromRotation(Lnet/minecraft/world/entity/projectile/Projectile$ProjectileFactory;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;FFF)Lnet/minecraft/world/entity/projectile/Projectile;"))
	private Projectile mayhem$thrown(Projectile projectile, @Local(argsOnly = true) LivingEntity entity) {
		if (projectile instanceof ThrownTrident trident && entity instanceof ServerPlayer player) {
			Sailor.onThrown(player, trident);
		}
		return projectile;
	}
}
