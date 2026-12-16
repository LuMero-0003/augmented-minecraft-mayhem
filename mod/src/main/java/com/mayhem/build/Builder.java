package com.mayhem.build;

import com.mayhem.Mayhem;
import com.mayhem.augment.ModAttributes;
import com.mayhem.skill.ModSounds;
import com.mayhem.skill.Skill;
import com.mayhem.skill.Skills;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import org.jspecify.annotations.Nullable;

/**
 * 건축가 시너지·증강(2026-12-14). mixin/BlockItemPlaceMixin이 부른다.
 * <ul>
 * <li>{@code block_save}(건축가 3): 놓은 블록이 확률로 줄지 않는다. {@code scaffold_infinite}(비계 달인): 비계·사다리는 줄지 않는다.
 * 서버만 판정하므로 줄지 않았으면 인벤토리를 다시 보낸다(클라이언트 예측 보정).</li>
 * <li>{@code pillar}(건축가 4): 웅크려 놓으면 위로 2칸 더(같은 블록 2개를 더 쓴다, 블록 엔티티·비어 있지 않은 칸 제외).</li>
 * <li>스킬 instant_fort(즉석 요새): 주변 7×7 둘레 3칸 높이에 부서지지 않는 벽 {@link #FORT_WALL}(10초 뒤 사라짐).</li>
 * </ul>
 */
public final class Builder {
	public static final int FORT_TICKS = 200;
	public static final int FORT_HALF = 3;
	public static final int FORT_HEIGHT = 3;

	public static Block register(String path, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties,
			boolean withItem) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Mayhem.id(path));
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
		if (withItem) {
			ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, Mayhem.id(path));
			Registry.register(BuiltInRegistries.ITEM, itemKey,
					new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		}
		return block;
	}

	public static final Block FORT_WALL = register("fort_wall", FortWallBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.STONE).strength(-1F, 3600000F).noLootTable().sound(BlockSoundSets.STONE).pushReaction(PushReaction.IMMOVEABLE),
			false);

	/** 휴대용 엄폐물 벽. 충돌 모양이 쏜 사람에 따라 달라 dynamicShape */
	public static final Block COVER = register("portable_cover", CoverBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.METAL).strength(-1F, 3600000F).noLootTable().sound(BlockSoundSets.METAL).dynamicShape()
			.pushReaction(PushReaction.IMMOVEABLE), false);

	public static final TagKey<Item> BLOCK_SAVE_EXCLUDED = TagKey.create(Registries.ITEM, Mayhem.id("block_save_excluded"));

	private Builder() {
	}

	public static void init() {
	}

	public static boolean keepBlock(@Nullable Player player, ItemStack stack) {
		if (!(player instanceof ServerPlayer server) || server.isCreative()) {
			return false;
		}
		boolean keep = ModAttributes.value(server, ModAttributes.SCAFFOLD_INFINITE) > 0
				&& (stack.is(Items.SCAFFOLDING) || stack.is(Items.LADDER));
		double chance = ModAttributes.value(server, ModAttributes.BLOCK_SAVE);
		keep |= chance > 0 && saveable(stack) && server.getRandom().nextDouble() < chance;
		return keep;
	}

	/** 건축가 3으로 아낄 수 있는 블록: 놓고 다시 캐면 복제되는 값진 블록과 내용물이 있는 블록은 제외 */
	public static boolean saveable(ItemStack stack) {
		return stack.getItem() instanceof BlockItem item && !(item.getBlock() instanceof EntityBlock) && !stack.is(BLOCK_SAVE_EXCLUDED);
	}

	public static void afterPlace(BlockPlaceContext context, ItemStack stack) {
		if (!(context.getPlayer() instanceof ServerPlayer player)) {
			return;
		}
		ServerLevel level = player.level();
		BlockPos pos = context.getClickedPos();
		BlockState state = level.getBlockState(pos);
		if (player.isShiftKeyDown() && ModAttributes.value(player, ModAttributes.PILLAR) > 0 && !(state.getBlock() instanceof EntityBlock)
				&& state.isCollisionShapeFullBlock(level, pos)) {
			for (int i = 1; i <= 2; i++) {
				BlockPos up = pos.above(i);
				if (!level.getBlockState(up).canBeReplaced() || !player.isCreative() && stack.isEmpty()
						|| !level.mayInteract(player, up)) {
					break;
				}
				level.setBlock(up, state, Block.UPDATE_ALL);
				if (!player.isCreative() && !stack.has(com.mayhem.item.ModItems.INFINITE)) {
					stack.shrink(1);
				}
			}
		}
		// 서버에서만 정한 결과(되돌린 수량·기둥)를 클라이언트에 맞춘다
		player.containerMenu.sendAllDataToRemote();
	}

	/** 휴대용 엄폐물(액티브): 바라보는 쪽 2칸 앞에 너비 3·높이 2 */
	public static boolean portableCover(Skill.Context c) {
		ServerPlayer player = c.player();
		net.minecraft.core.Direction facing = player.getDirection();
		BlockPos base = player.blockPosition().relative(facing, 2);
		int placed = 0;
		for (int side = -1; side <= 1; side++) {
			for (int up = 0; up < 2; up++) {
				if (CoverBlock.place(player, base.relative(facing.getClockWise(), side).above(up))) {
					placed++;
				}
			}
		}
		if (placed == 0) {
			return false;
		}
		Skills.sound(player, ModSounds.SKILL_COVER, 1F);
		Skills.cue(player, "shockwave", 6);
		return true;
	}

	/** 즉석 요새(액티브) */
	public static boolean instantFort(Skill.Context c) {
		ServerPlayer player = c.player();
		ServerLevel level = player.level();
		BlockPos center = player.blockPosition();
		int placed = 0;
		for (int dx = -FORT_HALF; dx <= FORT_HALF; dx++) {
			for (int dz = -FORT_HALF; dz <= FORT_HALF; dz++) {
				if (Math.abs(dx) != FORT_HALF && Math.abs(dz) != FORT_HALF) {
					continue;
				}
				for (int dy = 0; dy < FORT_HEIGHT; dy++) {
					BlockPos at = center.offset(dx, dy, dz);
					if (level.getBlockState(at).canBeReplaced() && level.getBlockState(at).getFluidState().isEmpty()) {
						level.setBlock(at, FORT_WALL.defaultBlockState(), Block.UPDATE_ALL);
						level.sendParticles(ParticleTypes.CLOUD, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 1, 0.2, 0.2, 0.2, 0);
						placed++;
					}
				}
			}
		}
		if (placed == 0) {
			return false;
		}
		Skills.sound(player, ModSounds.SKILL_INSTANT_FORT, 1F);
		return true;
	}

	/** 즉석 요새 벽: 부서지지 않고 {@link #FORT_TICKS} 뒤 스스로 사라진다(예약 tick은 청크와 함께 저장되어 다시 불러와도 지워진다). */
	public static class FortWallBlock extends Block {
		public FortWallBlock(Properties properties) {
			super(properties);
		}

		@Override
		protected void onPlace(BlockState state, net.minecraft.world.level.Level level, BlockPos pos, BlockState old, boolean moved) {
			if (!level.isClientSide()) {
				level.scheduleTick(pos, this, FORT_TICKS);
			}
		}

		@Override
		protected void tick(BlockState state, ServerLevel level, BlockPos pos, net.minecraft.util.RandomSource random) {
			level.removeBlock(pos, false);
			level.sendParticles(ParticleTypes.POOF, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 3, 0.3, 0.3, 0.3, 0.01);
		}
	}
}
