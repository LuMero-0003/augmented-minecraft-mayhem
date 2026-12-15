package com.mayhem.mining;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.network.OreSensePayload;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * 광석 감지: 속성 {@code mayhem:ore_sense} = 감지 반경(칸, 0이면 끔). 대상은 블록 태그 {@code mayhem:ore_sense}.
 * 서버가 {@link #PERIOD} tick마다 로드된 청크를 훑어 바뀐 경우만 S2C로 보내고, 클라이언트가 벽 너머 테두리로 표시한다.
 */
public final class OreSense {
	public static final int PERIOD = 20;
	public static final TagKey<Block> TARGETS = TagKey.create(Registries.BLOCK, Mayhem.id("ore_sense"));
	public static final Holder<Attribute> ATTRIBUTE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("ore_sense"), new RangedAttribute("attribute.name.mayhem.ore_sense", 0.0, 0.0, 32.0));
	private static final Map<UUID, List<BlockPos>> LAST_SENT = ServerMemory.map();

	private OreSense() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(OreSensePayload.TYPE, OreSensePayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD == 0) {
				server.getPlayerList().getPlayers().forEach(OreSense::update);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST_SENT.remove(handler.player.getUUID()));
	}

	public static int radius(ServerPlayer player) {
		AttributeInstance instance = player.getAttribute(ATTRIBUTE);
		return instance == null ? 0 : (int) Math.floor(instance.getValue());
	}

	static void update(ServerPlayer player) {
		int radius = player.isSpectator() ? 0 : radius(player);
		List<BlockPos> found = radius > 0 ? scan(player.level(), player.blockPosition(), radius) : List.of();
		List<BlockPos> previous = LAST_SENT.getOrDefault(player.getUUID(), List.of());
		if (found.equals(previous) || !ServerPlayNetworking.canSend(player, OreSensePayload.TYPE)) {
			return;
		}
		if (found.isEmpty()) {
			LAST_SENT.remove(player.getUUID());
		} else {
			LAST_SENT.put(player.getUUID(), found);
		}
		ServerPlayNetworking.send(player, new OreSensePayload(found));
	}

	/** center에서 radius 안(구), 로드된 청크의 대상 블록(가까운 순, 최대 {@link OreSensePayload#MAX}개). */
	public static List<BlockPos> scan(ServerLevel level, BlockPos center, int radius) {
		List<BlockPos> found = new ArrayList<>();
		long maxDist = (long) radius * radius;
		int minSectionY = Math.max(level.getMinSectionY(), (center.getY() - radius) >> 4);
		int maxSectionY = Math.min(level.getMaxSectionY(), (center.getY() + radius) >> 4);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int cx = (center.getX() - radius) >> 4; cx <= (center.getX() + radius) >> 4; cx++) {
			for (int cz = (center.getZ() - radius) >> 4; cz <= (center.getZ() + radius) >> 4; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) {
					continue;
				}
				LevelChunkSection[] sections = chunk.getSections();
				for (int sy = minSectionY; sy <= maxSectionY; sy++) {
					LevelChunkSection section = sections[level.getSectionIndexFromSectionY(sy)];
					if (section.hasOnlyAir() || !section.maybeHas(state -> state.is(TARGETS))) {
						continue;
					}
					for (int y = 0; y < 16; y++) {
						for (int z = 0; z < 16; z++) {
							for (int x = 0; x < 16; x++) {
								if (section.getBlockState(x, y, z).is(TARGETS)) {
									pos.set((cx << 4) + x, (sy << 4) + y, (cz << 4) + z);
									if (pos.distSqr(center) <= maxDist) {
										found.add(pos.immutable());
									}
								}
							}
						}
					}
				}
			}
		}
		found.sort(Comparator.comparingDouble(p -> p.distSqr(center)));
		return found.size() > OreSensePayload.MAX ? List.copyOf(found.subList(0, OreSensePayload.MAX)) : found;
	}
}
