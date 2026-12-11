package com.mayhem.augment.effect;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import com.mayhem.augment.AugmentDefinition.Mode;

/**
 * 지속: 보유하는 동안 무한 지속 상태 효과(예: 야간투시). 우유·사망으로 사라져도 다시 붙는다.
 * 증강을 잃으면 무한 지속인 같은 효과만 지운다(물약으로 얻은 시간제 효과는 그대로).
 * when(기본 always)이 맞는 동안만 붙는다(예: 밤에만, 전투 중에만 — {@link com.mayhem.augment.Conditions}).
 */
public record MobEffectEffect(Holder<MobEffect> effect, int amplifier, Mode mode,
		com.mayhem.augment.Conditions.When when) implements AugmentEffect {
	public static final String TYPE = "mob_effect";

	public static final MapCodec<MobEffectEffect> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			BuiltInRegistries.MOB_EFFECT.holderByNameCodec().fieldOf("effect").forGetter(MobEffectEffect::effect),
			Codec.intRange(0, 9).optionalFieldOf("amplifier", 0).forGetter(MobEffectEffect::amplifier),
			Mode.CODEC.optionalFieldOf("mode", Mode.ANY).forGetter(MobEffectEffect::mode),
			com.mayhem.augment.Conditions.When.CODEC.optionalFieldOf("when", com.mayhem.augment.Conditions.When.ALWAYS)
					.forGetter(MobEffectEffect::when)
	).apply(instance, MobEffectEffect::new));

	@Override
	public String type() {
		return TYPE;
	}
}
