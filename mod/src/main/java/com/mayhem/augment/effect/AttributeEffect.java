package com.mayhem.augment.effect;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/** 속성 수치 변경. 보유 중첩 수만큼 amount가 곱해진다. mode(기본 any)가 현재 게임 모드와 맞을 때만 켜진다. */
public record AttributeEffect(Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation,
		com.mayhem.augment.AugmentDefinition.Mode mode) implements AugmentEffect {
	public static final String TYPE = "attribute";

	public static final MapCodec<AttributeEffect> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Attribute.CODEC.fieldOf("attribute").forGetter(AttributeEffect::attribute),
			com.mojang.serialization.Codec.DOUBLE.fieldOf("amount").forGetter(AttributeEffect::amount),
			AttributeModifier.Operation.CODEC.optionalFieldOf("operation", AttributeModifier.Operation.ADD_VALUE)
					.forGetter(AttributeEffect::operation),
			com.mayhem.augment.AugmentDefinition.Mode.CODEC.optionalFieldOf("mode", com.mayhem.augment.AugmentDefinition.Mode.ANY)
					.forGetter(AttributeEffect::mode)
	).apply(instance, AttributeEffect::new));

	public AttributeEffect(Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation) {
		this(attribute, amount, operation, com.mayhem.augment.AugmentDefinition.Mode.ANY);
	}

	@Override
	public String type() {
		return TYPE;
	}
}
