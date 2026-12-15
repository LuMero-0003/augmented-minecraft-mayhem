package com.mayhem.combat;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * 잠시 관전 모드로 한자리에 묶어 두기(불사조 알, 역행). 시선만 움직일 수 있고 끝나면 원래 게임 모드로 돌아간다.
 * 원래 모드는 첨부 {@code mayhem:spectator_hold}에도 저장해, 묶인 채 서버가 꺼져도 다음 접속 때 되돌린다.
 * 묶인 동안 다른 곳(관리자 명령·배틀로얄 시작 등)에서 게임 모드를 바꾸면 그 모드를 존중하고 바로 푼다.
 */
public final class SpectatorHold {
	public record Saved(String mode, float flySpeed) {
		public static final Codec<Saved> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("mode").forGetter(Saved::mode),
				Codec.FLOAT.fieldOf("fly_speed").forGetter(Saved::flySpeed)).apply(i, Saved::new));
	}

	public static final AttachmentType<Saved> ATTACHMENT = AttachmentRegistry.<Saved>builder().persistent(Saved.CODEC)
			.buildAndRegister(Mayhem.id("spectator_hold"));

	private record Hold(ServerLevel level, Vec3 pos, int until, Consumer<ServerPlayer> onEnd) {
	}

	private static final Map<UUID, Hold> HOLDS = ServerMemory.map();

	private SpectatorHold() {
	}

	/** 배틀로얄 접속 끊김 처리(BrRespawn)가 원래 게임 모드를 보도록 BattleRoyale보다 먼저 등록한다. */
	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SpectatorHold::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> end(handler.player));
		ServerPlayerEvents.JOIN.register(SpectatorHold::restore);
	}

	public static boolean active(ServerPlayer player) {
		return HOLDS.containsKey(player.getUUID());
	}

	/** pos에 ticks 동안 묶는다. 끝나거나 접속을 끊으면 원래 모드로 돌린 뒤 onEnd를 부른다({@link #cancel}이면 부르지 않음). */
	public static void start(ServerPlayer player, Vec3 pos, int ticks, Consumer<ServerPlayer> onEnd) {
		if (!player.hasAttached(ATTACHMENT)) {
			player.setAttached(ATTACHMENT, new Saved(player.gameMode.getGameModeForPlayer().getName(),
					player.getAbilities().getFlyingSpeed()));
		}
		HOLDS.put(player.getUUID(), new Hold(player.level(), pos, player.level().getServer().getTickCount() + ticks, onEnd));
		player.setGameMode(GameType.SPECTATOR);
		player.getAbilities().setFlyingSpeed(0);
		player.onUpdateAbilities();
		player.setDeltaMovement(Vec3.ZERO);
	}

	/** onEnd 없이 푼다. */
	public static void cancel(ServerPlayer player) {
		if (HOLDS.remove(player.getUUID()) != null) {
			restore(player);
		}
	}

	private static void end(ServerPlayer player) {
		Hold hold = HOLDS.remove(player.getUUID());
		if (hold != null) {
			restore(player);
			hold.onEnd().accept(player);
		}
	}

	private static void restore(ServerPlayer player) {
		Saved saved = player.getAttached(ATTACHMENT);
		if (saved == null) {
			return;
		}
		player.removeAttached(ATTACHMENT);
		player.getAbilities().setFlyingSpeed(saved.flySpeed());
		if (player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR) {
			player.setCamera(player);
			player.setGameMode(GameType.byName(saved.mode(), GameType.SURVIVAL));
		}
		player.onUpdateAbilities();
	}

	private static void tick(MinecraftServer server) {
		for (UUID id : List.copyOf(HOLDS.keySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null) {
				HOLDS.remove(id);
				continue;
			}
			Hold hold = HOLDS.get(id);
			if (server.getTickCount() >= hold.until() || player.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
				end(player);
				continue;
			}
			// 다른 개체 시점으로 들어가거나 관전 메뉴로 이동해도 제자리로
			if (player.getCamera() != player) {
				player.setCamera(player);
			}
			if (player.level() != hold.level()) {
				player.teleportTo(hold.level(), hold.pos().x, hold.pos().y, hold.pos().z, Set.of(), player.getYRot(), player.getXRot(),
						true);
			} else if (player.position().distanceToSqr(hold.pos()) > 1.0E-4) {
				player.teleportTo(hold.pos().x, hold.pos().y, hold.pos().z);
			}
		}
	}
}
