package com.mayhem.engineer;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 지뢰(기술자): 보이지 않고(렌더 없음·윤곽 없음) 밟을 수 없는 블록. 설치자·설치자의 동물이 아닌 생명체가 들어오면 터진다(Engineer.detonate).
 * 설치자는 SavedData {@code mayhem:landmines}(Engineer.Mines)에 기록한다. 설치자에게만 2초마다 작은 표시 입자.
 */
public class LandmineBlock extends Block {
	public LandmineBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Shapes.empty();
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return Shapes.empty();
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		if (level instanceof ServerLevel serverLevel && placer != null) {
			Engineer.Mines.get(serverLevel).put(pos, placer.getUUID());
		}
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects,
			boolean pastEdges) {
		if (!(level instanceof ServerLevel serverLevel) || !(entity instanceof LivingEntity living) || !living.isAlive()
				|| living.isSpectator()) {
			return;
		}
		UUID owner = Engineer.Mines.get(serverLevel).owner(pos);
		if (owner != null && (owner.equals(living.getUUID()) || owner.equals(com.mayhem.pet.TamerBonus.owner(living)))) {
			return;
		}
		Engineer.detonate(serverLevel, pos, owner);
	}
}