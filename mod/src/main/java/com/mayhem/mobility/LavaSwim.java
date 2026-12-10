package com.mayhem.mobility;

import com.mayhem.Mayhem;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;

/**
 * 용암 수영: 속성 {@code mayhem:lava_swim} &gt; 0이면
 * 용암 피해·점화를 받지 않고(mixin/EntityLavaMixin), 용암 안에서 물과 같은 이동 계산을 쓰며(mixin/LivingEntityLavaTravelMixin),
 * 용암 속 시야가 화염 저항과 같다(클라이언트 LavaFogMixin). 이동은 클라이언트도 계산하므로 동기화 속성.
 */
public final class LavaSwim {
	public static final Holder<Attribute> ATTRIBUTE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("lava_swim"), new RangedAttribute("attribute.name.mayhem.lava_swim", 0.0, 0.0, 1.0).setSyncable(true));

	private LavaSwim() {
	}

	public static boolean has(Entity entity) {
		if (!(entity instanceof LivingEntity living)) {
			return false;
		}
		AttributeInstance instance = living.getAttribute(ATTRIBUTE);
		return instance != null && instance.getValue() > 0;
	}
}
