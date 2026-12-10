package com.mayhem.mining;

import com.mayhem.Mayhem;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 즉시 채굴: 속성 {@code mayhem:instant_mine} &gt; 0이면 블록 태그 {@code mayhem:instant_mine}(돌·심층암)을
 * 맞는 도구로 캘 때 한 번에 부순다. 파괴 진행도는 클라이언트도 계산하므로 속성은 동기화한다(mixin/BlockDestroyProgressMixin).
 */
public final class InstantMine {
	public static final TagKey<Block> TARGETS = TagKey.create(Registries.BLOCK, Mayhem.id("instant_mine"));
	public static final Holder<Attribute> ATTRIBUTE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("instant_mine"), new RangedAttribute("attribute.name.mayhem.instant_mine", 0.0, 0.0, 1.0).setSyncable(true));

	private InstantMine() {
	}

	public static boolean applies(Player player, BlockState state) {
		if (!state.is(TARGETS) || !player.hasCorrectToolForDrops(state)) {
			return false;
		}
		AttributeInstance instance = player.getAttribute(ATTRIBUTE);
		return instance != null && instance.getValue() > 0;
	}
}
