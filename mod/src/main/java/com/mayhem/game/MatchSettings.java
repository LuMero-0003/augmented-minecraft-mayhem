package com.mayhem.game;

import com.mayhem.Mayhem;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * 월드별 경기 부가 설정(2026-12-14, SavedData {@code mayhem:match_settings}): 배틀로얄 기본템, 미니맵 켜기,
 * 지난 배틀로얄의 첫 자기장 범위(새 판은 겹치지 않는 곳에서 시작). 월드를 초기화하면 함께 사라진다.
 */
public final class MatchSettings extends SavedData {
	/** 첫 자기장 범위: 중심과 한 변 길이. */
	public record Area(int x, int z, int size) {
		static final Codec<Area> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("x").forGetter(Area::x),
				Codec.INT.fieldOf("z").forGetter(Area::z),
				Codec.INT.fieldOf("size").forGetter(Area::size)
		).apply(i, Area::new));

		public boolean overlaps(double cx, double cz, double otherSize) {
			double half = (size + otherSize) / 2.0;
			return Math.abs(cx - x) < half && Math.abs(cz - z) < half;
		}
	}

	public static final int MAX_KIT = 41;

	private static final Codec<MatchSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
			ItemStack.CODEC.listOf().optionalFieldOf("kit", List.of()).forGetter(s -> s.kit),
			Codec.BOOL.optionalFieldOf("minimap", false).forGetter(s -> s.minimap),
			Area.CODEC.listOf().optionalFieldOf("used_areas", List.of()).forGetter(s -> s.usedAreas)
	).apply(i, MatchSettings::new));

	public static final SavedDataType<MatchSettings> TYPE = new SavedDataType<>(Mayhem.id("match_settings"),
			MatchSettings::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	private List<ItemStack> kit;
	private boolean minimap;
	private final List<Area> usedAreas;

	public MatchSettings() {
		this(List.of(), false, List.of());
	}

	private MatchSettings(List<ItemStack> kit, boolean minimap, List<Area> usedAreas) {
		this.kit = copy(kit);
		this.minimap = minimap;
		this.usedAreas = new ArrayList<>(usedAreas);
	}

	public static MatchSettings get(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}

	private static List<ItemStack> copy(List<ItemStack> items) {
		return items.stream().filter(s -> !s.isEmpty()).limit(MAX_KIT).map(ItemStack::copy).toList();
	}

	/** 배틀로얄 시작 시 참가자에게 주는 아이템(복사본). */
	public List<ItemStack> kit() {
		return copy(kit);
	}

	public void setKit(List<ItemStack> items) {
		kit = copy(items);
		setDirty();
	}

	public boolean minimap() {
		return minimap;
	}

	public void setMinimap(boolean on) {
		minimap = on;
		setDirty();
	}

	public List<Area> usedAreas() {
		return List.copyOf(usedAreas);
	}

	public void addUsedArea(Area area) {
		usedAreas.add(area);
		setDirty();
	}
}
