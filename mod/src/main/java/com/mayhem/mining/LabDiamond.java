package com.mayhem.mining;

import com.mayhem.Mayhem;
import com.mayhem.build.Builder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.StatFormatter;
import net.minecraft.stats.Stats;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

/**
 * 랩 그로운 다이아(에메랄드 증강 mine_king, 2026-12-14): 다이아 생산기 블록 {@code mayhem:lab_diamond_generator}가
 * {@link #PERIOD} tick마다 "랩 그로운 다이아몬드"(이름이 붙은 진짜 다이아몬드) {@link #MIN}~{@link #MAX}개를 위로 뱉는다.
 * 예약 tick이라 청크가 불러와져 있을 때만 돈다. 블록 엔티티 없이 아이템으로 떨군다(아이템은 바닐라처럼 5분 뒤 사라짐).
 * 획득 조건 통계 {@code mayhem:diamond_smelted}: 화로·용광로 결과 칸에서 다이아몬드를 꺼낸 수(mixin/FurnaceResultSlotMixin).
 */
public final class LabDiamond {
	public static final int PERIOD = 1200;
	public static final int MIN = 1;
	public static final int MAX = 16;
	public static final Identifier SMELT_STAT = Mayhem.id("diamond_smelted");

	public static final Block GENERATOR = Builder.register("lab_diamond_generator", GeneratorBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.DIAMOND).strength(5F, 6F).requiresCorrectToolForDrops().sound(BlockSoundSets.METAL).lightLevel(s -> 7), true);

	private LabDiamond() {
	}

	public static void init() {
		Registry.register(BuiltInRegistries.CUSTOM_STAT, SMELT_STAT, SMELT_STAT);
		Stats.CUSTOM.get(SMELT_STAT, StatFormatter.DEFAULT);
	}

	public static ItemStack labDiamonds(int count) {
		ItemStack stack = new ItemStack(Items.DIAMOND, count);
		stack.set(DataComponents.CUSTOM_NAME, Component.translatable("item.mayhem.lab_diamond").withStyle(ChatFormatting.AQUA));
		return stack;
	}

	public static class GeneratorBlock extends Block {
		public GeneratorBlock(Properties properties) {
			super(properties);
		}

		@Override
		protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
			if (!level.isClientSide() && !old.is(this)) {
				level.scheduleTick(pos, this, PERIOD);
			}
		}

		@Override
		protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
			Block.popResourceFromFace(level, pos, Direction.UP, labDiamonds(MIN + random.nextInt(MAX - MIN + 1)));
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 12, 0.3, 0.2, 0.3, 0);
			level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1F, 1.2F);
			level.scheduleTick(pos, this, PERIOD);
		}
	}
}
