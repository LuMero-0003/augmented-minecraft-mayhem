package com.mayhem.augment.effect;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mayhem.augment.AugmentDefinition;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;

/**
 * 조건형 패시브: 사건(event)이 일어나면 확률(chance)로 스킬(skill)을 발동한다. 쿨다운(tick) 동안은 다시 발동하지 않는다.
 * low_health는 피격 뒤 체력 비율이 threshold 이하일 때.
 * 선택 조건: blocks(mine 대상 블록, "#태그" 또는 id), held(주 손 아이템, "#태그" 또는 id), mode(게임 모드).
 * item은 스킬 인자(drop_item이 떨굴 아이템).
 */
public record TriggerEffect(Event event, String skill, float chance, int cooldown, float threshold, float power,
		Optional<RegistryFilter> blocks, Optional<RegistryFilter> held, Optional<Identifier> item,
		AugmentDefinition.Mode mode) implements AugmentEffect {
	public static final String TYPE = "trigger";

	public static final MapCodec<TriggerEffect> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Event.CODEC.fieldOf("event").forGetter(TriggerEffect::event),
			Codec.STRING.fieldOf("skill").forGetter(TriggerEffect::skill),
			Codec.floatRange(0F, 1F).optionalFieldOf("chance", 1F).forGetter(TriggerEffect::chance),
			Codec.intRange(0, 72_000).optionalFieldOf("cooldown", 0).forGetter(TriggerEffect::cooldown),
			Codec.floatRange(0F, 1F).optionalFieldOf("threshold", 0.3F).forGetter(TriggerEffect::threshold),
			Codec.floatRange(0F, 100F).optionalFieldOf("power", 1F).forGetter(TriggerEffect::power),
			RegistryFilter.CODEC.optionalFieldOf("blocks").forGetter(TriggerEffect::blocks),
			RegistryFilter.CODEC.optionalFieldOf("held").forGetter(TriggerEffect::held),
			Identifier.CODEC.optionalFieldOf("item").forGetter(TriggerEffect::item),
			AugmentDefinition.Mode.CODEC.optionalFieldOf("mode", AugmentDefinition.Mode.ANY).forGetter(TriggerEffect::mode)
	).apply(instance, TriggerEffect::new));

	public TriggerEffect(Event event, String skill, float chance, int cooldown, float threshold, float power) {
		this(event, skill, chance, cooldown, threshold, power, Optional.empty(), Optional.empty(), Optional.empty(),
				AugmentDefinition.Mode.ANY);
	}

	@Override
	public String type() {
		return TYPE;
	}

	public enum Event implements StringRepresentable {
		/** 플레이어가 생명체를 처치 */
		KILL,
		/** 플레이어가 생명체에게 피해를 줌 */
		HIT,
		/** 플레이어가 피해를 받음 */
		HURT,
		/** 피해를 받은 뒤 체력 비율이 threshold 이하 */
		LOW_HEALTH,
		/** 플레이어가 블록을 캠(blocks로 거름) */
		MINE,
		/** 몬스터 전용: 진영 몹이 죽을 때(undying은 죽음 직전, 나머지는 죽은 뒤) */
		DEATH;

		public static final Codec<Event> CODEC = StringRepresentable.fromEnum(Event::values);

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}
}
