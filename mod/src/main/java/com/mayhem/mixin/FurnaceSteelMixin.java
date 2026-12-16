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
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 강철: 허락되지 않은 용광로에서는 철 주괴 굽기 진행도를 0으로 묶는다(Blacksmith.canSmeltSteel).
 * 연료 칸이 비면(마지막 하나가 타는 중) 마지막으로 들어 있던 연료로 판정한다.
 */
@Mixin(AbstractFurnaceBlockEntity.class)
public abstract class FurnaceSteelMixin {
	@Shadow
	protected NonNullList<ItemStack> items;
	@Shadow
	private int cookingTimer;
	/** 마지막으로 연료 칸에 있던 연료가 강철용이 아니었는가(저장하지 않음: 다시 불러온 뒤 빈 칸이면 허용) */
	@Unique
	private boolean mayhem$otherFuel;

	@Inject(method = "serverTick", at = @At("HEAD"))
	private static void mayhem$steelGate(ServerLevel level, BlockPos pos, BlockState state, AbstractFurnaceBlockEntity furnace,
			CallbackInfo ci) {
		if (furnace instanceof BlastFurnaceBlockEntity) {
			FurnaceSteelMixin self = (FurnaceSteelMixin) (Object) furnace;
			ItemStack fuel = self.items.get(1);
			if (!fuel.isEmpty()) {
				self.mayhem$otherFuel = !fuel.is(Blacksmith.STEEL_FUELS);
			}
			if (Blacksmith.isSteelInput(self.items.get(0)) && (self.mayhem$otherFuel || !Blacksmith.canSmeltSteel(level, pos))) {
				self.cookingTimer = 0;
			}
		}
	}
}
