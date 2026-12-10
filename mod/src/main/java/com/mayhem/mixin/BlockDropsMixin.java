package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.mayhem.mining.MiningBonus;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

/** 플레이어가 캔 블록의 드롭에 채굴 행운·자동 제련을 적용한다(MiningBonus). */
@Mixin(Block.class)
public abstract class BlockDropsMixin {
	@WrapMethod(method = "getDrops(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemInstance;)Ljava/util/List;")
	private static List<ItemStack> mayhem$miningBonus(BlockState state, ServerLevel level, BlockPos pos,
			@Nullable BlockEntity blockEntity, @Nullable Entity entity, ItemInstance tool,
			Operation<List<ItemStack>> original) {
		if (entity instanceof ServerPlayer player && tool instanceof ItemStack stack) {
			return MiningBonus.drops(state, level, pos, player, stack,
					modified -> original.call(state, level, pos, blockEntity, entity, modified));
		}
		return original.call(state, level, pos, blockEntity, entity, tool);
	}
}
