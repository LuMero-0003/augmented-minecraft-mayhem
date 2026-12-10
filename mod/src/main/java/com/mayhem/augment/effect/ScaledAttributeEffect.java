package com.mayhem.augment.effect;

import com.mayhem.augment.AugmentDefinition;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import net.minecraft.core.Holder;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/**
 * 상태 비례 속성: amount × 배율(0~1, source가 정함) × 중첩. 서버가 주기적으로 다시 계산한다(ScaledEffects).
 * <ul>
 * <li>missing_health: 잃은 체력 비율(체력이 적을수록 커짐)</li>
 * <li>health_below: 체력 비율이 threshold 미만이면 1</li>
 * <li>scale: 크기 속성 - 1(크기 +100%당 amount)</li>
 * <li>sprint: 달리는 동안 seconds초에 걸쳐 0→1, 달리지 않으면 같은 속도로 감소</li>
 * <li>combat: 생명체와 피해를 주고받은 뒤 seconds초 동안 1</li>
 * </ul>
 */
public record ScaledAttributeEffect(Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation,
		Source source, float threshold, float seconds, AugmentDefinition.Mode mode) implements AugmentEffect {
	public static final String TYPE = "scaled_attribute";

	public static final MapCodec<ScaledAttributeEffect> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Attribute.CODEC.fieldOf("attribute").forGetter(ScaledAttributeEffect::attribute),
			Codec.DOUBLE.fieldOf("amount").forGetter(ScaledAttributeEffect::amount),
			AttributeModifier.Operation.CODEC.optionalFieldOf("operation", AttributeModifier.Operation.ADD_VALUE)
					.forGetter(ScaledAttributeEffect::operation),
			Source.CODEC.fieldOf("source").forGetter(ScaledAttributeEffect::source),
			Codec.floatRange(0F, 1F).optionalFieldOf("threshold", 0.5F).forGetter(ScaledAttributeEffect::threshold),
			Codec.floatRange(0.05F, 600F).optionalFieldOf("seconds", 3F).forGetter(ScaledAttributeEffect::seconds),
			AugmentDefinition.Mode.CODEC.optionalFieldOf("mode", AugmentDefinition.Mode.ANY)
					.forGetter(ScaledAttributeEffect::mode)
	).apply(instance, ScaledAttributeEffect::new));

	@Override
	public String type() {
		return TYPE;
	}

	public enum Source implements StringRepresentable {
		MISSING_HEALTH,
		HEALTH_BELOW,
		SCALE,
		SPRINT,
		COMBAT,
		/** 스킬 rampage가 켜진 뒤 seconds초 동안 1 */
		RAMPAGE;

		public static final Codec<Source> CODEC = StringRepresentable.fromEnum(Source::values);

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}
}
