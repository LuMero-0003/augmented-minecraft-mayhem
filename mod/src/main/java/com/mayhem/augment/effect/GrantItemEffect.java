package com.mayhem.augment.effect;

import com.mayhem.augment.AugmentDefinition;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.resources.Identifier;

/**
 * 아이템 1회 지급: 효과가 켜지면(증강 보유·시너지 단계 달성) 게임마다 한 번 item을 count개 준다(진행 중에만).
 * components(선택)는 바닐라 아이템 컴포넌트 패치(예: {"minecraft:unbreakable": {}}).
 * 지급 기록은 플레이어 첨부 mayhem:granted_items(ItemGrants)에 남고 새 게임에서 비워진다.
 */
public record GrantItemEffect(Identifier item, int count, DataComponentPatch components, AugmentDefinition.Mode mode)
		implements AugmentEffect {
	public static final String TYPE = "grant_item";

	public static final MapCodec<GrantItemEffect> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Identifier.CODEC.fieldOf("item").forGetter(GrantItemEffect::item),
			Codec.intRange(1, 64).optionalFieldOf("count", 1).forGetter(GrantItemEffect::count),
			DataComponentPatch.CODEC.optionalFieldOf("components", DataComponentPatch.EMPTY).forGetter(GrantItemEffect::components),
			AugmentDefinition.Mode.CODEC.optionalFieldOf("mode", AugmentDefinition.Mode.ANY).forGetter(GrantItemEffect::mode)
	).apply(instance, GrantItemEffect::new));

	@Override
	public String type() {
		return TYPE;
	}
}
