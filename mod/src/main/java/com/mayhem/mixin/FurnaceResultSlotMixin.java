package com.mayhem.mixin;

import com.mayhem.mining.LabDiamond;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.FurnaceResultSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 랩 그로운 다이아 획득 조건: 화로·용광로에서 구운 다이아몬드를 꺼낸 수(통계 mayhem:diamond_smelted) */
@Mixin(FurnaceResultSlot.class)
public abstract class FurnaceResultSlotMixin {
	@Shadow
	@Final
	private Player player;

	@Inject(method = "checkTakeAchievements", at = @At("HEAD"))
	private void mayhem$diamondSmelted(ItemStack stack, CallbackInfo ci) {
		if (player instanceof ServerPlayer server && stack.is(Items.DIAMOND)) {
			server.awardStat(LabDiamond.SMELT_STAT, Math.max(1, stack.getCount()));
		}
	}
}
