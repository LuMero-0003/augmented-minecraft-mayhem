package com.mayhem.command;

import com.mayhem.augment.AugmentDefinition;
import com.mayhem.augment.AugmentOffer;
import com.mayhem.augment.AugmentRegistry;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.PlayerAugmentData;
import com.mayhem.augment.TierWeights;
import com.mayhem.game.GamePhase;
import com.mayhem.game.GameState;
import net.minecraft.commands.arguments.IntegerArgument;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Collection;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionProviderCheck;

/**
 * /mayhem augment ...: 증강 테스트·관리 명령어.
 * open/reroll/pick은 이후 선택 GUI의 C2S 요청과 같은 AugmentService 경로를 탄다.
 */
final class AugmentCommands {
	private AugmentCommands() {
	}

	static LiteralArgumentBuilder<CommandSourceStack> build(PermissionProviderCheck<CommandSourceStack> gameMaster) {
		return Commands.literal("augment")
				.then(Commands.literal("open").executes(ctx -> open(ctx)))
				.then(Commands.literal("reroll")
						.then(Commands.argument("slot", IntegerArgument.integer(1, AugmentService.OFFER_SIZE))
								.executes(ctx -> reroll(ctx))))
				.then(Commands.literal("pick")
						.then(Commands.argument("slot", IntegerArgument.integer(1, AugmentService.OFFER_SIZE))
								.executes(ctx -> pick(ctx))))
				.then(Commands.literal("list")
						.executes(ctx -> list(ctx, ctx.getSource().getPlayerOrException()))
						.then(Commands.argument("target", EntityArgument.player())
								.executes(ctx -> list(ctx, EntityArgument.getPlayer(ctx, "target")))))
				.then(Commands.literal("grant").requires(gameMaster)
						.then(Commands.argument("targets", EntityArgument.players())
								.executes(ctx -> grant(ctx, 1))
								.then(Commands.argument("count", IntegerArgument.integer(1, 64))
										.executes(ctx -> grant(ctx, IntegerArgument.getInteger(ctx, "count"))))))
				.then(Commands.literal("xp").requires(gameMaster)
						.then(Commands.argument("targets", EntityArgument.players())
								.then(Commands.argument("amount", IntegerArgument.integer(1, 100_000))
										.executes(ctx -> giveXp(ctx, IntegerArgument.getInteger(ctx, "amount"))))))
				// G4 디버그: 특정 증강 지급·제거, 지정 등급 후보 강제 제시
				.then(Commands.literal("give").requires(gameMaster)
						.then(Commands.argument("targets", EntityArgument.players())
								.then(Commands.argument("augment", net.minecraft.commands.arguments.IdentifierArgument.id())
										.suggests(AugmentIdSuggestion.INSTANCE.toBrigadier())
										.executes(ctx -> give(ctx, 1))
										.then(Commands.argument("count", IntegerArgument.integer(1, 99))
												.executes(ctx -> give(ctx, IntegerArgument.getInteger(ctx, "count")))))))
				.then(Commands.literal("remove").requires(gameMaster)
						.then(Commands.argument("targets", EntityArgument.players())
								.then(Commands.argument("augment", net.minecraft.commands.arguments.IdentifierArgument.id())
										.suggests(AugmentIdSuggestion.INSTANCE.toBrigadier())
										.executes(ctx -> remove(ctx, 99))
										.then(Commands.argument("count", IntegerArgument.integer(1, 99))
												.executes(ctx -> remove(ctx, IntegerArgument.getInteger(ctx, "count")))))))
				.then(offerCommand(gameMaster))
				.then(Commands.literal("clear").requires(gameMaster)
						.then(Commands.argument("targets", EntityArgument.players()).executes(AugmentCommands::clear)))
				.then(Commands.literal("weights").requires(gameMaster)
						.then(Commands.argument("iron", IntegerArgument.integer(0, 10_000))
								.then(Commands.argument("gold", IntegerArgument.integer(0, 10_000))
										.then(Commands.argument("diamond", IntegerArgument.integer(0, 10_000))
												.executes(AugmentCommands::weights)))));
	}

	private static int open(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer player = ctx.getSource().getPlayerOrException();
		AugmentService.Result result = AugmentService.open(player);
		if (result != AugmentService.Result.OK) {
			return fail(ctx, result);
		}
		showOffer(ctx, AugmentService.data(player));
		return 1;
	}

	private static int reroll(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer player = ctx.getSource().getPlayerOrException();
		AugmentService.Result result = AugmentService.reroll(player, IntegerArgument.getInteger(ctx, "slot") - 1);
		if (result != AugmentService.Result.OK) {
			return fail(ctx, result);
		}
		showOffer(ctx, AugmentService.data(player));
		return 1;
	}

	private static int pick(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer player = ctx.getSource().getPlayerOrException();
		PlayerAugmentData before = AugmentService.data(player);
		int slot = IntegerArgument.getInteger(ctx, "slot") - 1;
		AugmentService.Result result = AugmentService.pick(player, slot);
		if (result != AugmentService.Result.OK) {
			return fail(ctx, result);
		}
		Identifier chosen = before.offer().orElseThrow().slots().get(slot).augment();
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.augment.picked", augmentName(chosen)), false);
		return 1;
	}

	private static int list(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
		PlayerAugmentData data = AugmentService.data(target);
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.augment.list.header",
				target.getDisplayName(), data.owned().size(), data.tokens()), false);
		for (Map.Entry<Identifier, Integer> entry : data.owned().entrySet()) {
			MutableComponent line = Component.literal(" - ").append(augmentName(entry.getKey()));
			AugmentRegistry.get(ctx.getSource().getServer(), entry.getKey()).ifPresent(def -> {
				line.append(Component.literal(" ["))
						.append(Component.translatable(def.tier().translationKey()))
						.append(Component.literal("]"));
				if (def.maxStacks() > 1) {
					line.append(Component.literal(" x" + entry.getValue()));
				}
			});
			ctx.getSource().sendSuccess(() -> line, false);
		}
		return data.owned().size();
	}

	private static int giveXp(CommandContext<CommandSourceStack> ctx, int amount) throws CommandSyntaxException {
		Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "targets");
		if (GameState.get(ctx.getSource().getServer()).phase() != GamePhase.RUNNING) {
			ctx.getSource().sendFailure(Component.translatable(AugmentService.Result.NOT_RUNNING.translationKey()));
			return 0;
		}
		targets.forEach(player -> AugmentService.addXp(player, amount));
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.augment.xp_given", amount, targets.size()), true);
		return targets.size();
	}

	private static int grant(CommandContext<CommandSourceStack> ctx, int count) throws CommandSyntaxException {
		Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "targets");
		targets.forEach(player -> AugmentService.grantTokens(player, count));
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.augment.granted", count, targets.size()), true);
		return targets.size();
	}

	private static LiteralArgumentBuilder<CommandSourceStack> offerCommand(
			net.minecraft.server.permissions.PermissionProviderCheck<CommandSourceStack> gameMaster) {
		var targets = Commands.argument("targets", EntityArgument.players());
		for (com.mayhem.augment.AugmentTier tier : com.mayhem.augment.AugmentTier.values()) {
			targets.then(Commands.literal(tier.getSerializedName()).executes(ctx -> offer(ctx, tier)));
		}
		return Commands.literal("offer").requires(gameMaster).then(targets);
	}

	private static int give(CommandContext<CommandSourceStack> ctx, int count) throws CommandSyntaxException {
		Identifier augment = net.minecraft.commands.arguments.IdentifierArgument.getId(ctx, "augment");
		if (AugmentRegistry.get(ctx.getSource().getServer(), augment).isEmpty()) {
			ctx.getSource().sendFailure(Component.translatable("mayhem.augment.unknown", augment.toString()));
			return 0;
		}
		int total = 0;
		for (ServerPlayer player : EntityArgument.getPlayers(ctx, "targets")) {
			int given = AugmentService.giveAugment(player, augment, count);
			total += given;
			int stacks = AugmentService.data(player).stacks(augment);
			ctx.getSource().sendSuccess(() -> given > 0
					? Component.translatable("mayhem.augment.given", augmentName(augment), given, player.getDisplayName())
					: Component.translatable("mayhem.augment.max_stacks", augmentName(augment), stacks,
							player.getDisplayName()), true);
		}
		return total;
	}

	private static int remove(CommandContext<CommandSourceStack> ctx, int count) throws CommandSyntaxException {
		Identifier augment = net.minecraft.commands.arguments.IdentifierArgument.getId(ctx, "augment");
		int total = 0;
		for (ServerPlayer player : EntityArgument.getPlayers(ctx, "targets")) {
			int removed = AugmentService.removeAugment(player, augment, count);
			total += removed;
			ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.augment.removed", augmentName(augment), removed,
					player.getDisplayName()), true);
		}
		return total;
	}

	private static int offer(CommandContext<CommandSourceStack> ctx, com.mayhem.augment.AugmentTier tier)
			throws CommandSyntaxException {
		int opened = 0;
		for (ServerPlayer player : EntityArgument.getPlayers(ctx, "targets")) {
			AugmentService.Result result = AugmentService.forceOffer(player, tier);
			if (result == AugmentService.Result.OK) {
				opened++;
				ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.augment.offer_forced",
						Component.translatable(tier.translationKey()), player.getDisplayName()), true);
			} else {
				ctx.getSource().sendFailure(Component.translatable(result.translationKey()));
			}
		}
		return opened;
	}

	private static int clear(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "targets");
		targets.forEach(AugmentService::clear);
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.augment.cleared", targets.size()), true);
		return targets.size();
	}

	private static int weights(CommandContext<CommandSourceStack> ctx) {
		TierWeights weights = new TierWeights(
				IntegerArgument.getInteger(ctx, "iron"),
				IntegerArgument.getInteger(ctx, "gold"),
				IntegerArgument.getInteger(ctx, "diamond"));
		if (weights.iron() + weights.gold() + weights.diamond() <= 0) {
			ctx.getSource().sendFailure(Component.translatable("mayhem.augment.weights_invalid"));
			return 0;
		}
		GameState.get(ctx.getSource().getServer()).setTierWeights(weights);
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.augment.weights_set",
				weights.iron(), weights.gold(), weights.diamond()), true);
		return 1;
	}

	private static void showOffer(CommandContext<CommandSourceStack> ctx, PlayerAugmentData data) {
		AugmentOffer offer = data.offer().orElseThrow();
		ctx.getSource().sendSuccess(() -> Component.translatable("mayhem.augment.offer.header",
				Component.translatable(offer.tier().translationKey()), data.tokens()), false);
		for (int i = 0; i < offer.slots().size(); i++) {
			AugmentOffer.Slot slot = offer.slots().get(i);
			int number = i + 1;
			MutableComponent line = Component.literal(" " + number + ". ").append(augmentName(slot.augment()))
					.append(Component.literal(" - "))
					.append(Component.translatable(descriptionKey(slot.augment())));
			AugmentRegistry.get(ctx.getSource().getServer(), slot.augment())
					.map(AugmentDefinition::tags)
					.filter(tags -> !tags.isEmpty())
					.ifPresent(tags -> line.append(Component.literal(" #" + String.join(" #", tags))));
			if (slot.rerolled()) {
				line.append(Component.translatable("mayhem.augment.offer.rerolled"));
			}
			ctx.getSource().sendSuccess(() -> line, false);
		}
	}

	private static int fail(CommandContext<CommandSourceStack> ctx, AugmentService.Result result) {
		ctx.getSource().sendFailure(Component.translatable(result.translationKey()));
		return 0;
	}

	static Component augmentName(Identifier id) {
		return Component.translatable("augment." + id.getNamespace() + "." + id.getPath());
	}

	static String descriptionKey(Identifier id) {
		return "augment." + id.getNamespace() + "." + id.getPath() + ".desc";
	}
}
