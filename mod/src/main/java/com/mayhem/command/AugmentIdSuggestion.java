package com.mayhem.command;

import com.mayhem.augment.AugmentRegistry;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.server.MinecraftServer;

/** 증강 id 자동완성(서버 레지스트리 기준). 26.4는 brigadier 람다 대신 CustomSuggestion만 받는다. */
final class AugmentIdSuggestion implements ServerOnlyCustomSuggestion {
	static final AugmentIdSuggestion INSTANCE = new AugmentIdSuggestion();

	private AugmentIdSuggestion() {
	}

	@Override
	public CompletableFuture<Suggestions> generate(MinecraftServer server,
			CommandContext<? extends SuggestionContext> context, SuggestionsBuilder builder) {
		String remaining = builder.getRemainingLowerCase();
		AugmentRegistry.lookup(server).listElements().map(holder -> holder.key().identifier().toString())
				.filter(id -> id.startsWith(remaining) || id.substring(id.indexOf(':') + 1).startsWith(remaining))
				.sorted().forEach(builder::suggest);
		return builder.buildFuture();
	}
}
