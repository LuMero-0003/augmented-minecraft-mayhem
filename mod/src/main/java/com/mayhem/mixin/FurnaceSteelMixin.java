package com.mayhem.mixin;

import com.mayhem.gear.Blacksmith;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 강철: 허락되지 않은 용광로에서는 철 주괴 굽기 진행도를 0으로 묶는다(Blacksmith.canSmeltSteel). */
@Mixin(AbstractFurnaceBlockEntity.class)
public abstract class FurnaceSteelMixin {
	@Shadow
	protected NonNullList<ItemStack> items;
	@Shadow
	private int cookingTimer;

	@Inject(method = "serverTick", at = @At("HEAD"))
	private static void mayhem$steelGate(ServerLevel level, BlockPos pos, BlockState state, AbstractFurnaceBlockEntity furnace,
			CallbackInfo ci) {
		if (furnace instanceof BlastFurnaceBlockEntity) {
			FurnaceSteelMixin self = (FurnaceSteelMixin) (Object) furnace;
			if (Blacksmith.isSteelInput(self.items.get(0)) && !Blacksmith.canSmeltSteel(level, pos, self.items.get(1))) {
				self.cookingTimer = 0;
			}
		}
	}
}
