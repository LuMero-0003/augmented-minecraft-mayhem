package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mayhem.loot.ChestLootBonus;
import net.minecraft.world.Container;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;

/**
 * 상자 전리품 생성(fill)을 감싸 연 플레이어의 상자 전리품 행운을 적용한다: 생성 동안 질 보정(가중치 평탄화),
 * 생성 직후 추가 굴림. 행운이 0이거나 플레이어 없이 열리면(호퍼) 바닐라 그대로.
 */
@Mixin(LootTable.class)
public abstract class LootTableFillMixin {
	@org.spongepowered.asm.mixin.Shadow
	@org.spongepowered.asm.mixin.Final
	private java.util.Optional<net.minecraft.resources.Identifier> randomSequence;
	@WrapMethod(method = "fill")
	private void mayhem$chestLootLuck(Container container, LootParams params, long seed, Operation<Void> original) {
		double luck = ChestLootBonus.luckOf(params);
		if (luck <= 0) {
			original.call(container, params, seed);
		} else {
			ChestLootBonus.withLuck(luck, () -> {
				original.call(container, params, seed);
				ChestLootBonus.addExtraRolls((LootTable) (Object) this, container, params, luck);
			});
		}
		// 플레이어가 처음 연 전리품 상자: 증강 경험치(호퍼 등 플레이어 없이 열린 경우 제외)
		if (params.contextMap().get(net.minecraft.world.level.storage.loot.parameters.LootContextParams.THIS_ENTITY)
				instanceof net.minecraft.server.level.ServerPlayer player) {
			com.mayhem.augment.AugmentXpSources.onLootContainerOpened(player, randomSequence.orElse(null));
			com.mayhem.game.BrRewards.onLootOpened(player, container);
		}
	}
}
