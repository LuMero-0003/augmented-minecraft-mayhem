package com.mayhem.loot;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.network.LootSensePayload;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * 미개봉 전리품 상자 감지: 속성 {@code mayhem:loot_sense} = 감지 반경(칸, 0이면 끔).
 * 서버가 {@link #PERIOD} tick마다 로드된 청크에서 루트 테이블이 남은 컨테이너(상자·통·항아리 등)를 찾아
 * 바뀐 경우만 S2C로 보낸다. 클라이언트는 벽 너머로 보이는 테두리로 표시한다. 수레 상자(엔티티)는 제외.
 */
public final class LootSense {
	public static final int PERIOD = 20;
	public static final Holder<Attribute> ATTRIBUTE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("loot_sense"), new RangedAttribute("attribute.name.mayhem.loot_sense", 0.0, 0.0, 64.0));
	private static final Map<UUID, List<BlockPos>> LAST_SENT = ServerMemory.map();

	private LootSense() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(LootSensePayload.TYPE, LootSensePayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD == 0) {
				server.getPlayerList().getPlayers().forEach(LootSense::update);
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
		if (found.equals(previous) || !ServerPlayNetworking.canSend(player, LootSensePayload.TYPE)) {
			return;
		}
		if (found.isEmpty()) {
			LAST_SENT.remove(player.getUUID());
		} else {
			LAST_SENT.put(player.getUUID(), found);
		}
		ServerPlayNetworking.send(player, new LootSensePayload(found));
	}

	/** center에서 radius 안, 로드된 청크의 미개봉 전리품 컨테이너(가까운 순, 최대 64개). */
	public static List<BlockPos> scan(ServerLevel level, BlockPos center, int radius) {
		List<BlockPos> found = new ArrayList<>();
		long maxDist = (long) radius * radius;
		int minX = (center.getX() - radius) >> 4;
		int maxX = (center.getX() + radius) >> 4;
		int minZ = (center.getZ() - radius) >> 4;
		int maxZ = (center.getZ() + radius) >> 4;
		for (int cx = minX; cx <= maxX; cx++) {
			for (int cz = minZ; cz <= maxZ; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
					if (blockEntity instanceof RandomizableContainer container && container.getLootTable() != null
							&& blockEntity.getBlockPos().distSqr(center) <= maxDist) {
						found.add(blockEntity.getBlockPos().immutable());
					}
				}
			}
		}
		found.sort(Comparator.comparingDouble(pos -> pos.distSqr(center)));
		return found.size() > LootSensePayload.MAX ? List.copyOf(found.subList(0, LootSensePayload.MAX)) : found;
	}
}
