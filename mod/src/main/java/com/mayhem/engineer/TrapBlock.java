package com.mayhem.engineer;

import com.mayhem.Mayhem;
import com.mayhem.combat.TimedModifiers;
import com.mayhem.skill.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 덫(덫 사냥꾼): 밟은 생명체(설치자 포함)를 {@link #HOLD_TICKS} 동안 묶는다. 발동하면 부서진다. 단단한 블록 위에만 놓인다. */
public class TrapBlock extends Block {
	public static final int HOLD_TICKS = 60;
	private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 2, 15);

	public TrapBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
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
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects,
			boolean pastEdges) {
		if (!(level instanceof ServerLevel serverLevel) || !(entity instanceof LivingEntity living) || !living.isAlive()
				|| living.isSpectator()) {
			return;
		}
		TimedModifiers.apply(living, Attributes.MOVEMENT_SPEED, Mayhem.id("trap"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL,
				HOLD_TICKS);
		TimedModifiers.apply(living, Attributes.JUMP_STRENGTH, Mayhem.id("trap"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL,
				HOLD_TICKS);
		living.setDeltaMovement(0, Math.min(0, living.getDeltaMovement().y), 0);
		living.needsSync = true;
		serverLevel.removeBlock(pos, false);
		serverLevel.playSound(null, pos, ModSounds.SKILL_TRAP, SoundSource.BLOCKS, 1F, 0.8F);
		serverLevel.sendParticles(ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 12, 0.3, 0.1, 0.3, 0.1);
		serverLevel.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,
				net.minecraft.world.level.block.Blocks.IRON_BARS.defaultBlockState()), pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5,
				16, 0.3, 0.1, 0.3, 0.1);
	}
}