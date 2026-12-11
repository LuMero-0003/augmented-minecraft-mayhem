package com.mayhem.mixin;

import com.mayhem.combat.Archery;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import com.llamalad7.mixinextras.sugar.Local;

/** 궁수: 활을 당긴 tick을 당기는 시간 배율로 나눠 위력을 계산한다(서버 판정). */
@Mixin(BowItem.class)
public abstract class BowDrawMixin {
	@ModifyArg(method = "releaseUsing", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/BowItem;getPowerForTime(I)F"))
	private int mayhem$drawTime(int ticks, @Local(argsOnly = true) ItemStack stack,
			@Local(argsOnly = true) LivingEntity entity) {
		double scale = Archery.drawScale(entity, stack);
		return scale == 1 ? ticks : (int) Math.floor(ticks / scale);
	}
}
