package com.mayhem.command;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.game.BattleRoyale;
import com.mayhem.game.GameState;
import com.mayhem.network.AdminNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.commands.arguments.IntegerArgument;
import com.mayhem.monster.MonsterAugments;
import com.mojang.brigadier.CommandDispatcher;
import java.util.List;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionProviderCheck;
import net.minecraft.server.permissions.Permissions;

/** /mayhem: 게임 단계·시작 전 설정 관리. 모든 판정은 서버에서 수행한다. */
public final class MayhemCommand {
	// Fabric Command API는 람다 requires()를 거부한다. vanilla PermissionProviderCheck를 사용해야 한다.
	private static final PermissionProviderCheck<CommandSourceStack> GAME_MASTER =
			Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER));

	private MayhemCommand() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal(Mayhem.MOD_ID)
				.then(Commands.literal("status").executes(MayhemCommand::status))
				.then(Commands.literal("mode")
						.requires(GAME_MASTER)
						.then(Commands.literal("battle_royale")
								.then(Commands.literal("on").executes(ctx -> setBattleRoyale(ctx, true)))
								.then(Commands.literal("off").executes(ctx -> setBattleRoyale(ctx, false)))))
				.then(Commands.literal("start")
						.requires(GAME_MASTER)
						.executes(MayhemCommand::start))
				.then(AugmentCommands.build(GAME_MASTER))
				.then(Commands.literal("menu")
						.requires(GAME_MASTER)
						.executes(ctx -> {
							AdminNetworking.sendState(ctx.getSource().getPlayerOrException(), true);
							return 1;
						}))
				.then(Commands.literal("monster")
						.then(Commands.literal("threat")
								.executes(MayhemCommand::showThreat)
								.then(Commands.argument("level", IntegerArgument.integer(0, 1000))
										.requires(GAME_MASTER)
										.executes(ctx -> setThreat(ctx, IntegerArgument.getInteger(ctx, "level"))))))
				.then(Commands.literal("reset")
						.requires(GAME_MASTER)
						.executes(MayhemCommand::reset))
				// G4 디버그: 스킬 쿨다운 초기화, 배틀로얄 진행 건너뛰기
				.then(Commands.literal("skill")
						.requires(GAME_MASTER)
						.then(Commands.literal("reset")
								.executes(ctx -> resetCooldowns(ctx, List.of(ctx.getSource().getPlayerOrException())))
								.then(Commands.argument("targets", net.minecraft.commands.arguments.EntityArgument.players())
										.executes(ctx -> resetCooldowns(ctx,
												net.minecraft.commands.arguments.EntityArgument.getPlayers(ctx, "targets"))))))
				.then(Commands.literal("br")
						.requires(GAME_MASTER)
						.then(Commands.literal("next_shrink").executes(ctx -> brSkip(ctx,
								com.mayhem.game.BattleRoyale.skipToNextShrink(ctx.getSource().getServer()), "next_shrink")))
						.then(Commands.literal("end_peace").executes(ctx -> brSkip(ctx,
								com.mayhem.game.BattleRoyale.endPeace(ctx.getSource().getServer()), "end_peace"))))
				.then(Commands.literal("preset")
						.requires(GAME_MASTER)
						.then(Commands.literal("list").executes(MayhemCommand::listPresets))
						.then(Commands.literal("save")
								.then(Commands.argument("name", net.minecraft.commands.arguments.StringArgument.word())
										.executes(ctx -> presetResult(ctx, "save", com.mayhem.game.Presets.save(
												ctx.getSource().getServer(), presetName(ctx))))))
						.then(Commands.literal("load")
								.then(Commands.argument("name", net.minecraft.commands.arguments.StringArgument.word())
										.executes(ctx -> presetResult(ctx, "load", com.mayhem.game.Presets.load(
												ctx.getSource().getServer(), presetName(ctx))))))));
	}

	private static int resetCooldowns(CommandContext<CommandSourceStack> ctx,
			java.util.Collection<net.minecraft.server.level.ServerPlayer> targets) {
		targets.forEach(com.mayhem.skill.SkillService::resetCooldowns);
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.skill.cooldowns_reset", targets.size()), true);
		return targets.size();
	}

	private static int brSkip(CommandContext<CommandSourceStack> ctx, com.mayhem.game.BattleRoyale.SkipResult result,
			String action) {
		if (result != com.mayhem.game.BattleRoyale.SkipResult.OK) {
			ctx.getSource().sendFailure(Component.translatable("mayhem.br.debug." + result.name().toLowerCase(java.util.Locale.ROOT)));
			return 0;
		}
		Mayhem.LOGGER.info("[debug] {} battle royale {}", ctx.getSource().getTextName(), action);
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.br.debug." + action), true);
		return 1;
	}

	private static String presetName(CommandContext<CommandSourceStack> ctx) {
		return net.minecraft.commands.arguments.StringArgument.getString(ctx, "name");
	}

	private static int listPresets(CommandContext<CommandSourceStack> ctx) {
		List<String> names = com.mayhem.game.Presets.list();
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.preset.list",
				names.isEmpty() ? "-" : String.join(", ", names)), false);
		return names.size();
	}

	private static int presetResult(CommandContext<CommandSourceStack> ctx, String verb, com.mayhem.game.Presets.Result result) {
		String name = presetName(ctx);
		if (result != com.mayhem.game.Presets.Result.OK) {
			ctx.getSource().sendFailure(Component.translatable(result.translationKey(), name));
			return 0;
		}
		Mayhem.LOGGER.info("{} {} preset {}", ctx.getSource().getTextName(), verb, name);
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.preset." + verb, name), true);
		return 1;
	}

	private static int showThreat(CommandContext<CommandSourceStack> ctx) {
		MinecraftServer server = ctx.getSource().getServer();
		GameState state = GameState.get(server);
		long minutes = state.elapsedTicks() / 1200;
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.monster.threat",
				MonsterAugments.threat(server), MonsterAugments.timeThreat(server), MonsterAugments.augmentThreat(server),
				minutes), false);
		return MonsterAugments.threat(server);
	}

	/** 테스트·조정용: 경과 시간을 해당 위협도의 시작 지점으로 맞춘다. */
	private static int setThreat(CommandContext<CommandSourceStack> ctx, int level) {
		MinecraftServer server = ctx.getSource().getServer();
		GameState state = GameState.get(server);
		state.setElapsedTicks((long) level * state.monsterRules().ticksPerThreat());
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.monster.threat_set", level), true);
		return level;
	}

	private static int status(CommandContext<CommandSourceStack> ctx) {
		GameState state = GameState.get(ctx.getSource().getServer());
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.command.status",
				Component.translatable(state.phase().translationKey()),
				modeName(state.battleRoyale())), false);
		return 1;
	}

	private static int setBattleRoyale(CommandContext<CommandSourceStack> ctx, boolean enabled) {
		GameState state = GameState.get(ctx.getSource().getServer());
		if (!state.isConfigurable()) {
			ctx.getSource().sendFailure(Component.translatable("mayhem.command.locked"));
			return 0;
		}
		state.setBattleRoyale(enabled);
		com.mayhem.augment.AugmentService.reapplyAll(ctx.getSource().getServer());
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.command.mode_set", modeName(enabled)), true);
		return 1;
	}

	private static int start(CommandContext<CommandSourceStack> ctx) {
		if (!startGame(ctx.getSource().getServer())) {
			ctx.getSource().sendFailure(Component.translatable("mayhem.command.already_started"));
			return 0;
		}
		return 1;
	}

	/** 명령어·관리자 메뉴 공통 시작 경로. @return 대기실이 아니라 시작하지 못했으면 false */
	/** 명령어·관리자 메뉴 공통 시작 요청: 시작 효과가 켜져 있으면 연출 뒤에 {@link #doStartGame}(StartEffects). */
	public static boolean startGame(MinecraftServer server) {
		return com.mayhem.game.StartEffects.requestStart(server);
	}

	public static boolean doStartGame(MinecraftServer server) {
		GameState state = GameState.get(server);
		if (!state.isConfigurable()) {
			return false;
		}
		state.start();
		// 새 게임: 접속자 전원의 증강 상태·인벤토리·상태 초기화(미접속자는 진행 중 처음 접속할 때)
		server.getPlayerList().getPlayers().forEach(player -> {
			if (AugmentService.resetIfNewGame(player)) {
				com.mayhem.game.PlayerReset.reset(player);
			}
		});
		// 시작 선택권: 시작 시점 접속자 전원
		server.getPlayerList().getPlayers().forEach(AugmentService::grantStartTokens);
		if (state.battleRoyale()) {
			BattleRoyale.onStart(server);
		}
		Mayhem.LOGGER.info("Game started (battle_royale={})", state.battleRoyale());
		server.getPlayerList().broadcastSystemMessage(
				Component.translatable("mayhem.broadcast.started", modeName(state.battleRoyale())), false);
		return true;
	}

	/** 명령어·관리자 메뉴 공통 대기실 복귀 경로(배틀로얄 월드보더·관전 복원 포함). */
	public static void resetGame(MinecraftServer server) {
		GameState.get(server).reset();
		BattleRoyale.onReset(server);
	}

	private static int reset(CommandContext<CommandSourceStack> ctx) {
		resetGame(ctx.getSource().getServer());
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.command.reset"), true);
		return 1;
	}

	private static Component modeName(boolean battleRoyale) {
		return Component.translatable(battleRoyale ? "mayhem.mode.battle_royale" : "mayhem.mode.survival_clear");
	}
}
