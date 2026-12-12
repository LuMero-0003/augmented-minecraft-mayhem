package com.mayhem.augment;

import com.mayhem.Mayhem;
import com.mayhem.game.GameState;
import com.mayhem.network.AugmentStatePayload;
import com.mayhem.network.GraveyardPayloads;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 묘지 선택(묘지 부활 II, 추후 상점 "증강 카드 무덤 더미"): 이번 게임에 제시됐지만 보유하지 않은 증강 전체 목록에서 하나를 골라 얻는다.
 * <ul>
 * <li>남은 선택 횟수는 플레이어 첨부 {@code mayhem:graveyard}(game_id별, 사망 시 유지). {@link #grant}로 1회 더한다.</li>
 * <li>목록은 서버가 그때그때 계산한다({@link AugmentService#graveyardPool}). 클라이언트가 보낸 id가 지금 목록에 있을 때만 준다.</li>
 * <li>S2C {@code mayhem:graveyard_state}(남은 횟수·목록·창 열기), C2S {@code mayhem:graveyard_pick}(증강 id).</li>
 * </ul>
 */
public final class Graveyard {
	public record Data(int gameId, int picks) {
		static final Codec<Data> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.INT.optionalFieldOf("game_id", 0).forGetter(Data::gameId),
				Codec.intRange(0, 999).optionalFieldOf("picks", 0).forGetter(Data::picks)
		).apply(instance, Data::new));
	}

	public static final AttachmentType<Data> ATTACHMENT = AttachmentRegistry.<Data>builder()
			.persistent(Data.CODEC).copyOnDeath().buildAndRegister(Mayhem.id("graveyard"));

	private Graveyard() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(GraveyardPayloads.State.TYPE, GraveyardPayloads.State.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(GraveyardPayloads.Pick.TYPE, GraveyardPayloads.Pick.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(GraveyardPayloads.Pick.TYPE,
				(payload, context) -> {
					AugmentService.Result result = pick(context.player(), payload.augment());
					if (result != AugmentService.Result.OK) {
						Mayhem.LOGGER.info("{} graveyard pick {} failed: {}", context.player().getPlainTextName(),
								payload.augment(), result);
						context.player().sendSystemMessage(Component.translatable(result.translationKey()), true);
					}
				});
	}

	/** 남은 선택 횟수(다른 게임의 기록이면 0). */
	public static int picks(ServerPlayer player) {
		Data data = player.getAttached(ATTACHMENT);
		int gameId = AugmentService.data(player).gameId();
		return data == null || data.gameId() != gameId ? 0 : data.picks();
	}

	private static void setPicks(ServerPlayer player, int picks) {
		player.setAttached(ATTACHMENT, new Data(AugmentService.data(player).gameId(), Math.max(0, picks)));
	}

	/** 선택 1회를 더하고 창을 연다. 되살릴 증강이 없으면 알리고 false. */
	public static boolean grant(ServerPlayer player) {
		if (AugmentService.graveyardPool(player).isEmpty()) {
			player.sendSystemMessage(Component.translatable("mayhem.augment.graveyard_empty"));
			return false;
		}
		setPicks(player, picks(player) + 1);
		player.sendSystemMessage(Component.translatable("mayhem.augment.graveyard_offer"));
		sync(player, true);
		return true;
	}

	/** 목록에서 하나를 고른다(서버 검증: 남은 횟수·진행 중·전투 중 아님·지금 목록에 있음). */
	public static AugmentService.Result pick(ServerPlayer player, Identifier augment) {
		MinecraftServer server = player.level().getServer();
		if (!GameState.get(server).isPlaying()) {
			return AugmentService.Result.NOT_RUNNING;
		}
		if (picks(player) <= 0) {
			return AugmentService.Result.NO_OFFER;
		}
		if (CombatTracker.inCombat(player)) {
			return AugmentService.Result.IN_COMBAT;
		}
		if (!AugmentService.graveyardPool(player).contains(augment)) {
			return AugmentService.Result.INVALID_SLOT;
		}
		setPicks(player, picks(player) - 1);
		AugmentService.revive(player, augment);
		sync(player, false);
		return AugmentService.Result.OK;
	}

	/** 남은 횟수가 있으면(또는 방금 다 썼으면) 목록을 보낸다. */
	public static void sync(ServerPlayer player, boolean open) {
		if (!ServerPlayNetworking.canSend(player, GraveyardPayloads.State.TYPE)) {
			return;
		}
		int picks = picks(player);
		MinecraftServer server = player.level().getServer();
		List<AugmentStatePayload.SlotView> entries = picks <= 0 ? List.of() : AugmentService.graveyardPool(player).stream()
				.map(id -> {
					var def = AugmentRegistry.get(server, id);
					return new AugmentStatePayload.SlotView(id, false,
							def.map(AugmentDefinition::tags).orElse(List.of()), def.flatMap(AugmentDefinition::icon),
							def.map(AugmentDefinition::tier).orElse(AugmentTier.IRON));
				}).toList();
		ServerPlayNetworking.send(player, new GraveyardPayloads.State(picks, entries, open));
	}
}
