package com.mayhem.explore;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.ModAttributes;
import com.mayhem.game.GameState;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * 게임마다 처음 발견한 것에 증강 경험치(서버 전용, 1초마다).
 * <ul>
 * <li>탐험가 9단계 {@code mayhem:structure_xp}(경험치): 처음 들어간 구조물 종류(구조물 id)마다. 발견은 시너지가 없어도
 * 게임 중 계속 기록하고, 시너지가 켜지면 그동안 발견한 종류도 바로 지급한다.</li>
 * <li>수집가 {@code mayhem:collector}(배율): 인벤토리에 처음 들어온 아이템 종류마다 희귀도별 경험치 × 배율
 * (일반 {@link #COMMON_XP}·고급·희귀·에픽). 증강을 얻은 순간 이미 가진 아이템은 보상 없이 본 것으로 친다.</li>
 * </ul>
 * 기록은 플레이어 첨부 {@code mayhem:discoveries}(game_id가 바뀌면 비움).
 */
public final class Discoveries {
	public static final int COMMON_XP = 2;
	public static final int UNCOMMON_XP = 5;
	public static final int RARE_XP = 10;
	public static final int EPIC_XP = 20;

	/** items에 이 id가 있으면 수집가 기록을 시작한 것(그 전 보유 아이템은 보상 없이 기록) */
	private static final Identifier COLLECTING = Mayhem.id("collector_started");

	public record Data(int gameId, Set<Identifier> structures, Set<Identifier> paidStructures, Set<Identifier> items,
			Set<Identifier> biomes) {
		static final Codec<Data> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.INT.fieldOf("game_id").forGetter(Data::gameId),
				Identifier.CODEC.listOf().xmap(l -> (Set<Identifier>) new HashSet<>(l), List::copyOf)
						.optionalFieldOf("structures", Set.of()).forGetter(Data::structures),
				Identifier.CODEC.listOf().xmap(l -> (Set<Identifier>) new HashSet<>(l), List::copyOf)
						.optionalFieldOf("paid_structures", Set.of()).forGetter(Data::paidStructures),
				Identifier.CODEC.listOf().xmap(l -> (Set<Identifier>) new HashSet<>(l), List::copyOf)
						.optionalFieldOf("items", Set.of()).forGetter(Data::items),
				Identifier.CODEC.listOf().xmap(l -> (Set<Identifier>) new HashSet<>(l), List::copyOf)
						.optionalFieldOf("biomes", Set.of()).forGetter(Data::biomes)
		).apply(instance, Data::new));

		static Data fresh(int gameId) {
			return new Data(gameId, new HashSet<>(), new HashSet<>(), new HashSet<>(), new HashSet<>());
		}

		Data copy() {
			return new Data(gameId, new HashSet<>(structures), new HashSet<>(paidStructures), new HashSet<>(items),
					new HashSet<>(biomes));
		}
	}

	public static final AttachmentType<Data> ATTACHMENT = AttachmentRegistry.<Data>builder()
			.persistent(Data.CODEC).copyOnDeath().buildAndRegister(Mayhem.id("discoveries"));

	private Discoveries() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 != 7) {
				return;
			}
			GameState state = GameState.get(server);
			if (!state.isPlaying()) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.isAlive() && !player.isSpectator()) {
					update(player, state.gameId());
				}
			}
		});
	}

	public static Data data(ServerPlayer player, int gameId) {
		Data data = player.getAttached(ATTACHMENT);
		return data == null || data.gameId() != gameId ? Data.fresh(gameId) : data.copy();
	}

	public static void update(ServerPlayer player, int gameId) {
		Data data = data(player, gameId);
		boolean changed = recordStructure(player, data);
		changed |= payStructures(player, data);
		changed |= collect(player, data);
		changed |= biome(player, data);
		if (changed) {
			player.setAttached(ATTACHMENT, data);
		}
	}

	private static boolean recordStructure(ServerPlayer player, Data data) {
		ServerLevel level = player.level();
		BlockPos pos = player.blockPosition();
		boolean changed = false;
		for (Structure structure : level.structureManager().getAllStructuresAt(pos).keySet()) {
			Identifier id = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(structure);
			if (id == null || data.structures().contains(id)) {
				continue;
			}
			// 26.4: 구조물 범위 안이어도 조각 위가 아니면 null을 돌려준다
			StructureStart start = level.structureManager().getStructureWithPieceAt(pos.getX(), pos.getY(), pos.getZ(), structure);
			if (start != null && !start.getPieces().isEmpty()) {
				data.structures().add(id);
				changed = true;
			}
		}
		return changed;
	}

	/** 지도 제작자 {@code mayhem:biome_xp}(경험치): 처음 들어간 생물 군계마다 */
	private static boolean biome(ServerPlayer player, Data data) {
		int xp = (int) ModAttributes.value(player, ModAttributes.BIOME_XP);
		if (xp <= 0) {
			return false;
		}
		Identifier id = player.level().getBiome(player.blockPosition()).unwrapKey().map(k -> k.identifier()).orElse(null);
		if (id == null || !data.biomes().add(id)) {
			return false;
		}
		AugmentService.earnXp(player, xp);
		player.sendSystemMessage(Component.translatable("mayhem.explore.biome",
				Component.translatable("biome." + id.getNamespace() + "." + id.getPath()), xp), true);
		return true;
	}

	private static boolean payStructures(ServerPlayer player, Data data) {
		int xp = (int) ModAttributes.value(player, ModAttributes.STRUCTURE_XP);
		if (xp <= 0) {
			return false;
		}
		boolean changed = false;
		for (Identifier id : data.structures()) {
			if (data.paidStructures().add(id)) {
				AugmentService.earnXp(player, xp);
				player.sendSystemMessage(Component.translatable("mayhem.explore.structure", id.getPath(), xp), true);
				changed = true;
			}
		}
		return changed;
	}

	private static boolean collect(ServerPlayer player, Data data) {
		double scale = ModAttributes.value(player, ModAttributes.COLLECTOR);
		if (scale <= 0) {
			return false;
		}
		boolean first = data.items().add(COLLECTING);
		boolean changed = first;
		int total = 0;
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			total += seen(data, stack, first);
		}
		for (var slot : net.minecraft.world.entity.EquipmentSlot.values()) {
			total += seen(data, player.getItemBySlot(slot), first);
		}
		if (total > 0) {
			int xp = (int) Math.round(total * scale);
			AugmentService.earnXp(player, xp);
			player.sendSystemMessage(Component.translatable("mayhem.collector.new", xp), true);
			changed = true;
		}
		return changed;
	}

	private static int seen(Data data, ItemStack stack, boolean silent) {
		if (stack.isEmpty()) {
			return 0;
		}
		Identifier id = stack.typeHolder().unwrapKey().map(key -> key.identifier()).orElse(null);
		if (id == null || !data.items().add(id) || silent) {
			return 0;
		}
		Rarity rarity = stack.getRarity();
		return switch (rarity) {
			case COMMON -> COMMON_XP;
			case UNCOMMON -> UNCOMMON_XP;
			case RARE -> RARE_XP;
			case EPIC -> EPIC_XP;
		};
	}
}
