package com.mayhem.mining;

import com.mayhem.Mayhem;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * 플레이어가 설치한 광석(c:ores) 위치(차원별 SavedData). 이 자리의 광석을 캐면 증강 경험치를 주지 않는다:
 * 섬세한 손길로 캐서 다시 놓거나, 늘 자기 자신이 떨어지는 고대 잔해로 경험치를 무한히 얻는 것을 막는다.
 * 피스톤으로 밀면 기록도 함께 옮긴다(BlockItemPlaceMixin·PistonMoveMixin).
 */
public final class PlacedOres extends SavedData {
	public static final Codec<PlacedOres> CODEC = Codec.LONG.listOf().xmap(PlacedOres::new,
			placed -> List.copyOf(placed.positions));
	public static final SavedDataType<PlacedOres> TYPE = new SavedDataType<>(Mayhem.id("placed_ores"),
			PlacedOres::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	private final LongSet positions = new LongOpenHashSet();

	private PlacedOres() {
	}

	private PlacedOres(List<Long> list) {
		positions.addAll(list);
	}

	public static PlacedOres get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(TYPE);
	}

	/** 블록이 놓인 뒤: 광석이면 기록한다. */
	public static void onPlaced(ServerLevel level, BlockPos pos, BlockState state) {
		if (state.is(ConventionalBlockTags.ORES) && get(level).positions.add(pos.asLong())) {
			get(level).setDirty();
		}
	}

	/** 블록을 캔 뒤: 플레이어가 놓은 광석이었는지(기록은 지운다). */
	public static boolean consume(ServerLevel level, BlockPos pos) {
		PlacedOres data = get(level);
		if (data.positions.remove(pos.asLong())) {
			data.setDirty();
			return true;
		}
		return false;
	}

	public static boolean isPlaced(ServerLevel level, BlockPos pos) {
		return get(level).positions.contains(pos.asLong());
	}

	/** 피스톤 이동: 밀리는 블록의 기록은 한 칸 옮기고, 부서지는 블록의 기록은 지운다. */
	public static void onPistonMove(ServerLevel level, List<BlockPos> pushed, List<BlockPos> destroyed, Direction direction) {
		PlacedOres data = get(level);
		boolean changed = false;
		for (BlockPos pos : destroyed) {
			changed |= data.positions.remove(pos.asLong());
		}
		LongSet moved = new LongOpenHashSet();
		for (BlockPos pos : pushed) {
			if (data.positions.remove(pos.asLong())) {
				moved.add(pos.relative(direction).asLong());
			}
		}
		if (!moved.isEmpty()) {
			data.positions.addAll(moved);
			changed = true;
		}
		if (changed) {
			data.setDirty();
		}
	}
}
