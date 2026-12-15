package com.mayhem.game;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.ModAttributes;
import com.mayhem.combat.Survivor;
import com.mayhem.skill.ModSounds;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * 배틀로얄 전용 증강(2026-12-14).
 * <ul>
 * <li>{@code camouflage}(위장): 3초 동안 아무 행동도 하지 않으면 이름표가 보이지 않는다(첨부 {@link #CAMOUFLAGED}, 모두에게 동기화,
 * 클라이언트 CamouflageNameMixin).</li>
 * <li>{@code supply_drop}(보급 투하): 자기장 축소가 시작될 때마다 근처 지면에 보급 상자(루트 테이블 {@code mayhem:chests/supply_drop}).</li>
 * <li>{@code bounty_hunter}(현상금 사냥꾼): 플레이어 처치 1위(나 제외)의 위치가 발광으로 보이고, 그를 처치하면 조각 5개.</li>
 * </ul>
 */
public final class BrPerks {
	public static final int CAMOUFLAGE_TICKS = 60;
	public static final int BOUNTY_FRAGMENTS = 5;
	public static final ResourceKey<LootTable> SUPPLY_LOOT = ResourceKey.create(Registries.LOOT_TABLE, Mayhem.id("chests/supply_drop"));

	public static final AttachmentType<Boolean> CAMOUFLAGED = AttachmentRegistry.<Boolean>builder()
			.syncWith(ByteBufCodecs.BOOL.cast(), AttachmentSyncPredicate.all())
			.buildAndRegister(Mayhem.id("camouflaged"));

	private BrPerks() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BrPerks::tick);
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			LAST_POS.remove(handler.player.getUUID());
			IDLE.remove(handler.player.getUUID());
		});
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			if (killer instanceof ServerPlayer hunter && killed instanceof ServerPlayer victim
					&& ModAttributes.value(hunter, ModAttributes.BOUNTY_HUNTER) > 0 && GameState.get(level.getServer()).battleRoyale()
					&& victim.getUUID().equals(topKiller(level.getServer(), hunter))) {
				AugmentService.addFragments(hunter, BOUNTY_FRAGMENTS);
				hunter.sendSystemMessage(Component.translatable("mayhem.br.bounty_claimed", victim.getDisplayName(), BOUNTY_FRAGMENTS));
			}
		});
	}

	private static java.util.UUID topKiller(MinecraftServer server, ServerPlayer except) {
		java.util.UUID best = null;
		int kills = 0;
		for (Map.Entry<String, PlayerStats> entry : GameState.get(server).stats().entrySet()) {
			java.util.UUID id = java.util.UUID.fromString(entry.getKey());
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null || player == except || player.isSpectator() || entry.getValue().playerKills() <= kills) {
				continue;
			}
			kills = entry.getValue().playerKills();
			best = id;
		}
		return best;
	}

	private static final Map<java.util.UUID, net.minecraft.world.phys.Vec3> LAST_POS = ServerMemory.map();
	private static final Map<java.util.UUID, Integer> IDLE = ServerMemory.map();

	/**
	 * 위장용 정지 tick: 자리를 지키고 이동 입력·공격·아이템 사용이 없으면 센다. 시선(마우스)은 움직여도 된다
	 * (2026-12-14: 시선 0.5°만 흔들려도 초기화되어 실제 플레이에서 발동하지 않던 문제).
	 */
	static int idleTicks(ServerPlayer player) {
		return IDLE.getOrDefault(player.getUUID(), 0);
	}

	private static void trackIdle(ServerPlayer player) {
		net.minecraft.world.phys.Vec3 pos = player.position();
		net.minecraft.world.phys.Vec3 last = LAST_POS.put(player.getUUID(), pos);
		var input = player.getLastClientInput();
		boolean idle = last != null && last.distanceToSqr(pos) < 1.0E-4 && !input.forward() && !input.backward() && !input.left()
				&& !input.right() && !input.jump() && !player.isUsingItem() && !player.isSwinging();
		IDLE.put(player.getUUID(), idle ? IDLE.getOrDefault(player.getUUID(), 0) + 1 : 0);
	}

	private static void tick(MinecraftServer server) {
		boolean battleRoyale = GameState.get(server).battleRoyale() && GameState.get(server).isPlaying();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			trackIdle(player);
			boolean hide = battleRoyale && ModAttributes.value(player, ModAttributes.CAMOUFLAGE) > 0
					&& idleTicks(player) >= CAMOUFLAGE_TICKS;
			if (hide != Boolean.TRUE.equals(player.getAttached(CAMOUFLAGED))) {
				if (hide) {
					player.setAttached(CAMOUFLAGED, true);
					// 자기 이름표는 보이지 않으므로 켜졌다는 것을 본인에게 알린다
					player.sendSystemMessage(Component.translatable("mayhem.br.camouflaged"), true);
				} else {
					player.removeAttached(CAMOUFLAGED);
				}
			}
			if (battleRoyale && server.getTickCount() % 20 == 0 && ModAttributes.value(player, ModAttributes.BOUNTY_HUNTER) > 0) {
				java.util.UUID top = topKiller(server, player);
				ServerPlayer target = top == null ? null : server.getPlayerList().getPlayer(top);
				if (target != null && target.level() == player.level()) {
					com.mayhem.stealth.Scout.mark(player, target, 30);
				}
			}
		}
	}

	public static void supplyDrop(ServerPlayer player) {
		if (ModAttributes.value(player, ModAttributes.SUPPLY_DROP) <= 0) {
			return;
		}
		ServerLevel level = player.level();
		double angle = player.getRandom().nextDouble() * Math.PI * 2;
		double distance = 6 + player.getRandom().nextDouble() * 6;
		int x = (int) Math.floor(player.getX() + Math.cos(angle) * distance);
		int z = (int) Math.floor(player.getZ() + Math.sin(angle) * distance);
		level.getChunk(x >> 4, z >> 4);
		BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
		if (!level.getWorldBorder().isWithinBounds(pos) || !level.getBlockState(pos).canBeReplaced()) {
			pos = player.blockPosition();
		}
		level.setBlock(pos, Blocks.BARREL.defaultBlockState(), 3);
		if (level.getBlockEntity(pos) instanceof RandomizableContainer container) {
			container.setLootTable(SUPPLY_LOOT, player.getRandom().nextLong());
		}
		level.sendParticles(ParticleTypes.FIREWORK, pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5, 40, 0.3, 2, 0.3, 0.05);
		level.playSound(null, pos, ModSounds.SKILL_SUPPLY_DROP, SoundSource.PLAYERS, 1.5F, 1F);
		player.sendSystemMessage(Component.translatable("mayhem.br.supply_drop", pos.getX(), pos.getY(), pos.getZ()));
	}
}
