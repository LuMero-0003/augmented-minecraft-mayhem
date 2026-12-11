package com.mayhem.farm;

import com.mayhem.Mayhem;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * 농부 시너지: 속성 {@code mayhem:crop_growth}(성장 속도 +배율, 1 = +100%)가 있으면 주변
 * ({@link #RADIUS}칸, 위아래 {@link #HEIGHT}칸) 블록 태그 {@code mayhem:farmer_growable}(농작물·묘목 등)에
 * 무작위 틱을 추가로 준다. 바닐라 무작위 틱 확률(randomTickSpeed / 4096 per tick)에 배율을 곱한 만큼을
 * {@link #PERIOD} tick마다 한 번에 굴린다. 여러 플레이어 범위가 겹치면 더해진다.
 */
public final class CropGrowth {
	public static final int PERIOD = 20;
	public static final int RADIUS = 8;
	public static final int HEIGHT = 3;
	public static final Holder<Attribute> ATTRIBUTE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("crop_growth"), new RangedAttribute("attribute.name.mayhem.crop_growth", 0.0, 0.0, 20.0));
	/** 농부 증강·시너지 범위 배율 증가(대농장주 +9 = 10배) */
	public static final Holder<Attribute> FARM_RANGE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("farm_range"), new RangedAttribute("attribute.name.mayhem.farm_range", 0.0, 0.0, 20.0));
	public static final TagKey<Block> GROWABLE = TagKey.create(Registries.BLOCK, Mayhem.id("farmer_growable"));

	private CropGrowth() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD == 0) {
				server.getPlayerList().getPlayers().forEach(player -> grow(player, PERIOD));
			}
		});
	}

	/** @param ticks 몇 tick 분량의 추가 무작위 틱을 굴릴지 */
	public static int grow(ServerPlayer player, int ticks) {
		double bonus = player.getAttributeValue(ATTRIBUTE);
		if (bonus <= 0 || player.isSpectator()) {
			return 0;
		}
		ServerLevel level = player.level();
		int speed = level.getGameRules().get(GameRules.RANDOM_TICK_SPEED);
		double chance = bonus * speed * ticks / 4096.0;
		RandomSource random = level.getRandom();
		int[] ticked = {0};
		forEachGrowable(level, player.blockPosition(), radius(player, RADIUS), HEIGHT, pos -> {
			// 확률이 1을 넘으면 정수 부분만큼은 확정으로 준다
			int times = (int) chance + (random.nextDouble() < chance - (int) chance ? 1 : 0);
			for (int i = 0; i < times; i++) {
				BlockState current = level.getBlockState(pos);
				if (current.is(GROWABLE) && current.isRandomlyTicking()) {
					current.randomTick(level, pos, random);
					ticked[0]++;
				}
			}
		});
		return ticked[0];
	}

	/** 농부 효과 범위: 기본 반경 × (1 + mayhem:farm_range) */
	public static int radius(ServerPlayer player, int base) {
		return (int) Math.round(base * (1 + player.getAttributeValue(FARM_RANGE)));
	}

	/**
	 * 로드된 청크에서 상자 범위(수평 radius, 위아래 height) 안의 {@link #GROWABLE} 블록마다 호출한다.
	 * 해당 블록이 없는 청크 섹션은 건너뛰어 넓은 범위(대농장주)도 가볍게 돈다.
	 */
	public static void forEachGrowable(ServerLevel level, BlockPos center, int radius, int height,
			java.util.function.Consumer<BlockPos> action) {
		int minY = center.getY() - height;
		int maxY = center.getY() + height;
		int minSectionY = Math.max(level.getMinSectionY(), minY >> 4);
		int maxSectionY = Math.min(level.getMaxSectionY(), maxY >> 4);
		java.util.List<BlockPos> found = new java.util.ArrayList<>();
		for (int cx = (center.getX() - radius) >> 4; cx <= (center.getX() + radius) >> 4; cx++) {
			for (int cz = (center.getZ() - radius) >> 4; cz <= (center.getZ() + radius) >> 4; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) {
					continue;
				}
				LevelChunkSection[] sections = chunk.getSections();
				for (int sy = minSectionY; sy <= maxSectionY; sy++) {
					LevelChunkSection section = sections[level.getSectionIndexFromSectionY(sy)];
					if (section.hasOnlyAir() || !section.maybeHas(state -> state.is(GROWABLE))) {
						continue;
					}
					for (int y = Math.max(0, minY - (sy << 4)); y <= Math.min(15, maxY - (sy << 4)); y++) {
						for (int z = 0; z < 16; z++) {
							int wz = (cz << 4) + z;
							if (Math.abs(wz - center.getZ()) > radius) {
								continue;
							}
							for (int x = 0; x < 16; x++) {
								int wx = (cx << 4) + x;
								if (Math.abs(wx - center.getX()) <= radius && section.getBlockState(x, y, z).is(GROWABLE)) {
									found.add(new BlockPos(wx, (sy << 4) + y, wz));
								}
							}
						}
					}
				}
			}
		}
		found.forEach(action);
	}
}
