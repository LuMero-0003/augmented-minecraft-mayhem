package com.mayhem.client;

import com.mayhem.Mayhem;
import com.mayhem.combat.Crits;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;

/** 무기 툴팁에 무기별 치명타 확률 보너스를 아이콘과 함께 적는다(2026-12-14, combat/Crits.weaponBonus). */
public final class CritTooltip {
	/** 폰트 assets/mayhem/font/icons.json의 치명타 아이콘 글리프. */
	public static final Component ICON = Component.literal("\uE000")
			.withStyle(style -> style.withFont(new FontDescription.Resource(Mayhem.id("icons"))).withColor(ChatFormatting.WHITE));

	private CritTooltip() {
	}

	public static void register() {
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			double bonus = Crits.weaponBonus(stack);
			if (bonus <= 0) {
				return;
			}
			Component line = Component.translatable("item.mayhem.crit_bonus", ICON, Math.round(bonus * 100))
					.withStyle(ChatFormatting.GOLD);
			lines.add(Math.min(1, lines.size()), line);
		});
	}
}