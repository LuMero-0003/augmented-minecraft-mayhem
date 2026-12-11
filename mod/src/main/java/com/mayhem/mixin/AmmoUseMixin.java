package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mayhem.combat.Archery;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 무한 II: 활(쇠뇌수면 쇠뇌)에서 탄약 소모량을 0으로(바닐라 무한과 같이 주울 수 없는 화살이 된다). */
@Mixin(ProjectileWeaponItem.class)
public abstract class AmmoUseMixin {
	@ModifyExpressionValue(method = "useAmmo", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;processAmmoUse(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;I)I"))
	private static int mayhem$infinite(int used, ItemStack weapon, ItemStack ammo, LivingEntity shooter, boolean extra) {
		return Archery.infinite(shooter, weapon) ? 0 : used;
	}
}
