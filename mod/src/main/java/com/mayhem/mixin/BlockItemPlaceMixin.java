package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mayhem.item.ModItems;
import com.mayhem.mining.PlacedOres;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 플레이어가 놓은 광석을 기록한다(PlacedOres: 다시 캐도 증강 경험치 없음).
 * 표식 {@code mayhem:infinite}가 있는 블록 아이템(횃불지기의 횃불)은 놓아도 줄지 않는다.
 */
@Mixin(BlockItem.class)
public abstract class BlockItemPlaceMixin {
	@Inject(method = "place", at = @At("RETURN"))
	private void mayhem$recordPlacedOre(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
		if (cir.getReturnValue().consumesAction() && context.getLevel() instanceof ServerLevel level) {
			PlacedOres.onPlaced(level, context.getClickedPos(), level.getBlockState(context.getClickedPos()));
		}
	}

	@WrapMethod(method = "place")
	private InteractionResult mayhem$infinite(BlockPlaceContext context, Operation<InteractionResult> original) {
		ItemStack stack = context.getItemInHand();
		// 건축가 3·비계 달인(2026-12-14): 확률·종류에 따라 줄지 않음, 건축가 4: 웅크려 놓으면 기둥
		boolean keep = stack.has(ModItems.INFINITE) || com.mayhem.build.Builder.keepBlock(context.getPlayer(), stack);
		int count = stack.getCount();
		InteractionResult result = original.call(context);
		if (keep && stack.getCount() < count) {
			stack.setCount(count);
		}
		if (result.consumesAction()) {
			com.mayhem.build.Builder.afterPlace(context, stack);
		}
		return result;
	}
}
