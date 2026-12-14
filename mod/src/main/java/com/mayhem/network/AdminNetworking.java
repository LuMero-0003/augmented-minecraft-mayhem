package com.mayhem.network;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.command.MayhemCommand;
import com.mayhem.game.ClearSettings;
import com.mayhem.game.GameState;
import com.mayhem.monster.MonsterAugments;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

/** 관리자 메뉴 패킷의 서버 처리. 모든 변경은 게임마스터 권한을 확인하고 로그를 남긴다. */
public final class AdminNetworking {
	private static final int MAX_GIVE = 100_000;

	private AdminNetworking() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(AdminStatePayload.TYPE, AdminStatePayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(AdminActionPayload.TYPE, AdminActionPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(AdminActionPayload.TYPE,
				(payload, context) -> handle(context.player(), payload));
	}

	public static boolean isAdmin(ServerPlayer player) {
		return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	public static void sendState(ServerPlayer player, boolean open) {
		if (!ServerPlayNetworking.canSend(player, AdminStatePayload.TYPE)) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		GameState state = GameState.get(server);
		ServerPlayNetworking.send(player, new AdminStatePayload(open, state.phase(), state.battleRoyale(),
				state.elapsedTicks(), com.mayhem.monster.MonsterFaction.get(server).rounds(), AdminSettings.of(state), state.clearSettings(),
				server.getPlayerList().getPlayers().stream().map(ServerPlayer::getPlainTextName).toList(),
				com.mayhem.game.Presets.list(),
				com.mayhem.augment.AugmentRegistry.lookup(server).listElements()
						.sorted(java.util.Comparator.comparing((net.minecraft.core.Holder.Reference<com.mayhem.augment.AugmentDefinition> h)
								-> h.value().tier()).thenComparing(h -> h.key().identifier().toString()))
						.map(h -> new AdminStatePayload.AugmentEntry(h.key().identifier(), h.value().tier(), h.value().tags()))
						.toList(),
				startEffectView(server),
				new AdminStatePayload.MatchView(com.mayhem.game.MatchSettings.get(server).kit().size(),
						com.mayhem.game.MatchSettings.get(server).minimap())));
	}

	private static AdminStatePayload.StartEffectView startEffectView(MinecraftServer server) {
		com.mayhem.game.StartEffects.Data data = com.mayhem.game.StartEffects.data(server);
		return new AdminStatePayload.StartEffectView(data.mode().ordinal(), data.selected(), data.excluded(), data.count());
	}

	static void handle(ServerPlayer admin, AdminActionPayload payload) {
		String who = admin.getPlainTextName();
		if (!isAdmin(admin)) {
			Mayhem.LOGGER.warn("Ignored admin action {} from non-admin {}", payload.action(), who);
			return;
		}
		MinecraftServer server = admin.level().getServer();
		GameState state = GameState.get(server);
		switch (payload.action()) {
			case REQUEST_STATE -> {
			}
			case APPLY_SETTINGS -> {
				AdminSettings settings = payload.settings().orElse(null);
				if (settings == null || !settings.isValid()) {
					Mayhem.LOGGER.warn("Ignored invalid admin settings from {}: {}", who, settings);
				} else {
					Mayhem.LOGGER.info("{} changed settings: {} -> {}", who, AdminSettings.of(state), settings);
					state.setTierWeights(settings.tierWeights());
					state.setXpRules(settings.xpRules());
					state.setMonsterRules(settings.monsterRules());
					state.setFragmentRules(settings.fragmentRules());
					if (!settings.battleRoyale().equals(state.battleRoyaleSettings())) {
						if (state.isConfigurable()) {
							state.setBattleRoyaleSettings(settings.battleRoyale());
						} else {
							Mayhem.LOGGER.warn("Kept battle royale rules from {}: locked in phase {}", who, state.phase());
						}
					}
				}
			}
			case SET_BATTLE_ROYALE -> {
				if (state.isConfigurable()) {
					state.setBattleRoyale(payload.value() != 0);
					com.mayhem.augment.AugmentService.reapplyAll(server);
					Mayhem.LOGGER.info("{} set battle royale {}", who, state.battleRoyale());
				}
			}
			case START -> {
				if (MayhemCommand.startGame(server)) {
					Mayhem.LOGGER.info("{} started the game from the admin menu", who);
				}
			}
			case RESET -> {
				MayhemCommand.resetGame(server);
				Mayhem.LOGGER.info("{} reset the game to lobby", who);
			}
			case GIVE_TOKENS, GIVE_XP, GIVE_FRAGMENTS, CLEAR_PLAYER, GIVE_AUGMENT, REMOVE_AUGMENT, FORCE_OFFER ->
					playerAction(server, admin, payload);
			case START_EFFECT_MODE, START_EFFECT_SELECT, START_EFFECT_EXCLUDE -> {
				if (!state.isConfigurable()) {
					Mayhem.LOGGER.warn("Ignored start effect change from {}: phase {}", who, state.phase());
				} else if (payload.action() == AdminActionPayload.Action.START_EFFECT_MODE) {
					com.mayhem.game.StartEffects.Mode[] modes = com.mayhem.game.StartEffects.Mode.values();
					if (payload.value() >= 0 && payload.value() < modes.length) {
						com.mayhem.game.StartEffects.setMode(server, modes[payload.value()]);
						Mayhem.LOGGER.info("{} set start effect mode {}", who, modes[payload.value()]);
					}
				} else {
					com.mayhem.game.StartEffects.Effect.of(payload.target()).ifPresentOrElse(effect -> {
						if (payload.action() == AdminActionPayload.Action.START_EFFECT_SELECT) {
							com.mayhem.game.StartEffects.setSelected(server, effect);
						} else {
							com.mayhem.game.StartEffects.toggleExcluded(server, effect);
						}
						Mayhem.LOGGER.info("{} {} start effect {}", who, payload.action(), effect.id());
					}, () -> Mayhem.LOGGER.warn("Ignored unknown start effect {} from {}", payload.target(), who));
				}
			}
			case MONSTER_DRAFT -> {
				boolean ok = com.mayhem.monster.MonsterDraft.forceRound(server);
				Mayhem.LOGGER.info("[debug] {} forced a monster draft round: {}", who, ok);
				if (!ok) {
					admin.sendSystemMessage(Component.translatable("mayhem.monster.inactive"), true);
				}
			}
			case START_EFFECT_COUNT -> {
				if (state.isConfigurable()) {
					com.mayhem.game.StartEffects.setCount(server, payload.value());
					Mayhem.LOGGER.info("{} set start effect count {}", who, payload.value());
				}
			}
			case SET_MINIMAP -> {
				com.mayhem.game.MatchSettings.get(server).setMinimap(payload.value() != 0);
				Mayhem.LOGGER.info("{} set minimap {}", who, payload.value() != 0);
				com.mayhem.game.Minimap.syncAll(server);
			}
			case BR_SET_CENTER -> {
				if (state.isConfigurable()) {
					var settings = state.battleRoyaleSettings();
					state.setBattleRoyaleSettings(settings.withOptions(settings.options().withCenter(admin.getBlockX(),
							admin.getBlockZ())));
					Mayhem.LOGGER.info("{} set battle royale center {} {}", who, admin.getBlockX(), admin.getBlockZ());
					admin.sendSystemMessage(Component.translatable("mayhem.admin.br.center_set", admin.getBlockX(),
							admin.getBlockZ()), true);
				}
			}
			case BR_KIT -> {
				if (state.isConfigurable()) {
					java.util.List<net.minecraft.world.item.ItemStack> items = new java.util.ArrayList<>();
					if (payload.value() == 1) {
						for (int i = 0; i < admin.getInventory().getContainerSize(); i++) {
							items.add(admin.getInventory().getItem(i));
						}
					}
					com.mayhem.game.MatchSettings.get(server).setKit(items);
					int size = com.mayhem.game.MatchSettings.get(server).kit().size();
					Mayhem.LOGGER.info("{} set battle royale kit ({} stacks)", who, size);
					admin.sendSystemMessage(Component.translatable("mayhem.admin.br.kit_saved", size), true);
				}
			}
			case MONSTER_RESET -> {
				com.mayhem.monster.MonsterDraft.resetFaction(server);
				Mayhem.LOGGER.info("[debug] {} reset the monster faction", who);
			}
			case RESET_COOLDOWNS -> {
				server.getPlayerList().getPlayers().forEach(com.mayhem.skill.SkillService::resetCooldowns);
				Mayhem.LOGGER.info("[debug] {} reset all skill cooldowns", who);
				admin.sendSystemMessage(Component.translatable("mayhem.skill.cooldowns_reset",
						server.getPlayerList().getPlayerCount()), true);
			}
			case BR_NEXT_SHRINK, BR_END_PEACE -> {
				boolean shrink = payload.action() == AdminActionPayload.Action.BR_NEXT_SHRINK;
				var result = shrink ? com.mayhem.game.BattleRoyale.skipToNextShrink(server)
						: com.mayhem.game.BattleRoyale.endPeace(server);
				Mayhem.LOGGER.info("[debug] {} {}: {}", who, payload.action(), result);
				admin.sendSystemMessage(Component.translatable("mayhem.br.debug." + (result == com.mayhem.game.BattleRoyale.SkipResult.OK
						? (shrink ? "next_shrink" : "end_peace") : result.name().toLowerCase(java.util.Locale.ROOT))), true);
			}
			case SAVE_PRESET, LOAD_PRESET -> {
				boolean save = payload.action() == AdminActionPayload.Action.SAVE_PRESET;
				com.mayhem.game.Presets.Result result = save ? com.mayhem.game.Presets.save(server, payload.target())
						: com.mayhem.game.Presets.load(server, payload.target());
				Mayhem.LOGGER.info("{} {} preset '{}': {}", who, save ? "saved" : "loaded", payload.target(), result);
				admin.sendSystemMessage(result == com.mayhem.game.Presets.Result.OK
						? Component.translatable(save ? "mayhem.preset.save" : "mayhem.preset.load", payload.target())
						: Component.translatable(result.translationKey(), payload.target()), true);
			}
			case SET_CLEAR -> {
				ClearSettings clear = payload.clear().orElse(null);
				if (clear == null || !state.isConfigurable() || !clear.isValid(server)) {
					Mayhem.LOGGER.warn("Ignored clear settings from {} (phase {}): {}", who, state.phase(), clear);
				} else {
					Mayhem.LOGGER.info("{} changed clear settings: {} -> {}", who, state.clearSettings(), clear);
					state.setClearSettings(clear);
				}
			}
		}
		// 메뉴 키로 요청한 경우(REQUEST_STATE, value 1)만 화면을 연다. 나머지는 열린 화면 갱신.
		sendState(admin, payload.action() == AdminActionPayload.Action.REQUEST_STATE && payload.value() == 1);
	}

	private static void playerAction(MinecraftServer server, ServerPlayer admin, AdminActionPayload payload) {
		String who = admin.getPlainTextName();
		ServerPlayer target = server.getPlayerList().getPlayerByName(payload.target());
		if (target == null) {
			Mayhem.LOGGER.warn("Admin {} targeted unknown player {}", who, payload.target());
			return;
		}
		int amount = payload.value();
		AdminActionPayload.Action action = payload.action();
		boolean needsAmount = action != AdminActionPayload.Action.CLEAR_PLAYER && action != AdminActionPayload.Action.FORCE_OFFER;
		if (needsAmount && (amount < 1 || amount > MAX_GIVE)) {
			Mayhem.LOGGER.warn("Admin {} sent out-of-range amount {}", who, amount);
			return;
		}
		boolean augmentAction = action == AdminActionPayload.Action.GIVE_AUGMENT || action == AdminActionPayload.Action.REMOVE_AUGMENT;
		if (augmentAction && (payload.augment().isEmpty()
				|| com.mayhem.augment.AugmentRegistry.get(server, payload.augment().get()).isEmpty())) {
			Mayhem.LOGGER.warn("Admin {} sent unknown augment {}", who, payload.augment());
			return;
		}
		if (action == AdminActionPayload.Action.FORCE_OFFER && (amount < 0 || amount >= com.mayhem.augment.AugmentTier.values().length)) {
			Mayhem.LOGGER.warn("Admin {} sent invalid tier {}", who, amount);
			return;
		}
		switch (action) {
			case GIVE_TOKENS -> AugmentService.grantTokens(target, amount);
			case GIVE_XP -> AugmentService.addXp(target, amount);
			case GIVE_FRAGMENTS -> AugmentService.addFragments(target, amount);
			case CLEAR_PLAYER -> AugmentService.clear(target);
			case GIVE_AUGMENT -> {
				int given = AugmentService.giveAugment(target, payload.augment().get(), amount);
				admin.sendSystemMessage(given > 0
						? Component.translatable("mayhem.augment.given", augmentName(payload.augment().get()), given, target.getDisplayName())
						: Component.translatable("mayhem.augment.max_stacks", augmentName(payload.augment().get()),
								AugmentService.data(target).stacks(payload.augment().get()), target.getDisplayName()), true);
			}
			case REMOVE_AUGMENT -> admin.sendSystemMessage(Component.translatable("mayhem.augment.removed",
					augmentName(payload.augment().get()), AugmentService.removeAugment(target, payload.augment().get(), amount),
					target.getDisplayName()), true);
			case FORCE_OFFER -> {
				var tier = com.mayhem.augment.AugmentTier.values()[amount];
				AugmentService.Result result = AugmentService.forceOffer(target, tier);
				admin.sendSystemMessage(result == AugmentService.Result.OK
						? Component.translatable("mayhem.augment.offer_forced", Component.translatable(tier.translationKey()),
								target.getDisplayName())
						: Component.translatable(result.translationKey()), true);
			}
			default -> throw new IllegalStateException();
		}
		Mayhem.LOGGER.info("{} ran {} ({}{}) on {}", who, action, amount,
				payload.augment().map(id -> ", " + id).orElse(""), target.getPlainTextName());
	}

	private static Component augmentName(net.minecraft.resources.Identifier id) {
		return Component.translatable("augment." + id.getNamespace() + "." + id.getPath());
	}
}
