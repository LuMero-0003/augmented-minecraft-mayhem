package com.mayhem.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 간이 대장간 용광로: 바닐라 연료 연소 시간 계산을 그대로 쓴다. */
@Mixin(AbstractFurnaceBlockEntity.class)
public interface FurnaceInvoker {
	@Invoker("getBurnDuration")
	int mayhem$burnDuration(ServerLevel level, ItemStack fuel);

	@Invoker("getSpeedMultiplier")
	float mayhem$speedMultiplier(ServerLevel level, ItemStack fuel);
}
