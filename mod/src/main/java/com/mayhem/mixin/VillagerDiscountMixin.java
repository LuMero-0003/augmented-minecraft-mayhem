package com.mayhem.mixin;

import com.mayhem.augment.ModAttributes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 단골손님 {@code mayhem:trade_discount}: 거래 화면을 열 때 첫 번째 값(가격)을 기본가 × 값만큼 깎는다(바닐라 영웅 효과와 같은 방식, 최소 1). */
@Mixin(Villager.class)
public abstract class VillagerDiscountMixin {
	@Inject(method = "updateSpecialPrices", at = @At("TAIL"))
	private void mayhem$regularCustomer(Player player, CallbackInfo ci) {
		double discount = ModAttributes.value(player, ModAttributes.TRADE_DISCOUNT);
		if (discount <= 0) {
			return;
		}
		for (MerchantOffer offer : ((Villager) (Object) this).getOffers()) {
			int cut = Math.max(1, Mth.floor(offer.getBaseCostA().getCount() * discount));
			offer.addToSpecialPriceDiff(-cut);
		}
	}
}