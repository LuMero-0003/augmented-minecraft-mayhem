package com.mayhem.farm;

import com.mayhem.Mayhem;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Player;

/** 소식가·대식가: 허기 소모량 배율 변화 {@code mayhem:hunger_rate}(-0.5 = 절반, +1 = 2배). */
public final class Appetite {
	public static final Holder<Attribute> HUNGER_RATE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("hunger_rate"), new RangedAttribute("attribute.name.mayhem.hunger_rate", 0.0, -1.0, 10.0));

	private Appetite() {
	}

	public static float scale(Player player, float exhaustion) {
		if (player.level().isClientSide()) {
			return exhaustion;
		}
		double rate = player.getAttributeValue(HUNGER_RATE);
		return rate == 0 ? exhaustion : (float) (exhaustion * Math.max(0, 1 + rate));
	}

	public static void init() {
	}
}
