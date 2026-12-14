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
 * <li>always / out_of_combat / night / day / dark / night_or_dark / alone / drawback: 조건이 맞으면 1({@link com.mayhem.augment.Conditions})</li>
 * </ul>
 * drawback(기본 false): 종족 증강 단점이면 true — 종족 시너지 4단계에서 꺼진다.
 * held(선택): 손에 든 아이템이 필터("#ns:tag" 또는 "ns:id")와 맞을 때만 켜진다. hand는 main_hand(기본)·off_hand.
 */
public record ScaledAttributeEffect(Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation,
		Source source, float threshold, float seconds, AugmentDefinition.Mode mode,
		java.util.Optional<RegistryFilter> held, Hand hand, boolean drawback) implements AugmentEffect {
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
					.forGetter(ScaledAttributeEffect::mode),
			RegistryFilter.CODEC.optionalFieldOf("held").forGetter(ScaledAttributeEffect::held),
			Hand.CODEC.optionalFieldOf("hand", Hand.MAIN_HAND).forGetter(ScaledAttributeEffect::hand),
			Codec.BOOL.optionalFieldOf("drawback", false).forGetter(ScaledAttributeEffect::drawback)
	).apply(instance, ScaledAttributeEffect::new));

	public enum Hand implements StringRepresentable {
		MAIN_HAND, OFF_HAND;

		public static final Codec<Hand> CODEC = StringRepresentable.fromEnum(Hand::values);

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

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
		RAMPAGE,
		/** 자기장 축소가 시작된 뒤 seconds초 동안 1(BuffTimers "shrink") */
		SHRINK,
		/** 2026-12-14: 순간이동한 뒤(BuffTimers "teleport"), 부활한 뒤("respawn"), 최후의 저항이 발동한 뒤("last_stand") seconds초 동안 1 */
		TELEPORTED, RESPAWNED, LAST_STAND,
		ALWAYS, OUT_OF_COMBAT, NIGHT, DAY, DARK, NIGHT_OR_DARK, ALONE, DRAWBACK, IN_WATER, OUT_OF_WATER, NEAR_LEAVES, MORNING, LOW_HEALTH,
		SOLO, ON_SOIL, OUTSIDE_BORDER;

		/** 조건형 source면 해당 조건, 아니면 null */
		public com.mayhem.augment.Conditions.@org.jspecify.annotations.Nullable When condition() {
			return switch (this) {
				case ALWAYS -> com.mayhem.augment.Conditions.When.ALWAYS;
				case OUT_OF_COMBAT -> com.mayhem.augment.Conditions.When.OUT_OF_COMBAT;
				case NIGHT -> com.mayhem.augment.Conditions.When.NIGHT;
				case DAY -> com.mayhem.augment.Conditions.When.DAY;
				case DARK -> com.mayhem.augment.Conditions.When.DARK;
				case NIGHT_OR_DARK -> com.mayhem.augment.Conditions.When.NIGHT_OR_DARK;
				case ALONE -> com.mayhem.augment.Conditions.When.ALONE;
				case DRAWBACK -> com.mayhem.augment.Conditions.When.DRAWBACK;
				case IN_WATER -> com.mayhem.augment.Conditions.When.IN_WATER;
				case OUT_OF_WATER -> com.mayhem.augment.Conditions.When.OUT_OF_WATER;
				case NEAR_LEAVES -> com.mayhem.augment.Conditions.When.NEAR_LEAVES;
				case MORNING -> com.mayhem.augment.Conditions.When.MORNING;
				case LOW_HEALTH -> com.mayhem.augment.Conditions.When.LOW_HEALTH;
				case SOLO -> com.mayhem.augment.Conditions.When.SOLO;
				case ON_SOIL -> com.mayhem.augment.Conditions.When.ON_SOIL;
				case OUTSIDE_BORDER -> com.mayhem.augment.Conditions.When.OUTSIDE_BORDER;
				default -> null;
			};
		}

		public static final Codec<Source> CODEC = StringRepresentable.fromEnum(Source::values);

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}
}
