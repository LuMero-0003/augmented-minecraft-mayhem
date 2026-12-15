package com.mayhem.build;

import com.mayhem.ServerMemory;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 휴대용 엄폐물 벽(2026-12-16): 부서지지 않고 {@link #TICKS} 뒤 스스로 사라진다. 세운 사람의 투사체는 통과한다.
 * 화살은 자기 칸의 충돌 모양을 엔티티 없이 물어보고 박힌 것으로 처리하므로, 엔티티가 없는 질의에는 빈 모양을 돌려준다.
 */
public class CoverBlock extends Block {
	public static final int TICKS = 120;
	/** 클라이언트는 세운 사람을 모르므로 이 거리 안의 사람이 쏜 투사체를 통과시킨다(예측용, 판정은 서버) */
	private static final double CLIENT_OWNER_RANGE = 4;

	private record Place(ResourceKey<Level> dimension, BlockPos pos) {
	}

	private static final Map<Place, UUID> OWNERS = ServerMemory.map();

	public CoverBlock(Properties properties) {
		super(properties);
	}

	/** @return 세웠으면 true */
	static boolean place(ServerPlayer owner, BlockPos pos) {
		ServerLevel level = owner.level();
		if (!level.getBlockState(pos).canBeReplaced() || !level.getBlockState(pos).getFluidState().isEmpty()) {
			return false;
		}
		OWNERS.put(new Place(level.dimension(), pos.immutable()), owner.getUUID());
		level.setBlock(pos, Builder.COVER.defaultBlockState(), Block.UPDATE_ALL);
		return true;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter getter, BlockPos pos, CollisionContext context) {
		Entity entity = context instanceof EntityCollisionContext entityContext ? entityContext.getEntity() : null;
		if (entity == null) {
			return Shapes.empty();
		}
		if (entity instanceof Projectile projectile && projectile.getOwner() != null) {
			Entity owner = projectile.getOwner();
			boolean mine = entity.level().isClientSide()
					? owner.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= CLIENT_OWNER_RANGE * CLIENT_OWNER_RANGE
					: owner.getUUID().equals(OWNERS.get(new Place(entity.level().dimension(), pos.immutable())));
			if (mine) {
				return Shapes.empty();
			}
		}
		return Shapes.block();
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
		if (!level.isClientSide()) {
			level.scheduleTick(pos, this, TICKS);
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		OWNERS.remove(new Place(level.dimension(), pos.immutable()));
		level.removeBlock(pos, false);
		level.sendParticles(ParticleTypes.POOF, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 3, 0.3, 0.3, 0.3, 0.01);
	}
}
