package com.mayhem.augment;

import com.mayhem.Mayhem;
import java.util.Optional;
import net.fabricmc.fabric.api.event.registry.DynamicRegistries;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;

/** 증강·시너지 정의 레지스트리. /reload로 다시 읽히는 reloadable 레지스트리다(서버 전용, 클라이언트 동기화 없음). */
public final class AugmentRegistry {
	public static final ResourceKey<Registry<AugmentDefinition>> KEY = ResourceKey.createRegistryKey(Mayhem.id("augment"));
	public static final ResourceKey<Registry<SynergyDefinition>> SYNERGY_KEY =
			ResourceKey.createRegistryKey(Mayhem.id("synergy"));

	private AugmentRegistry() {
	}

	public static void register() {
		DynamicRegistries.registerReloadable(KEY, AugmentDefinition.CODEC);
		DynamicRegistries.registerReloadable(SYNERGY_KEY, SynergyDefinition.CODEC);
	}

	public static HolderLookup.RegistryLookup<AugmentDefinition> lookup(MinecraftServer server) {
		return server.reloadableRegistries().lookup().lookupOrThrow(KEY);
	}

	public static HolderLookup.RegistryLookup<SynergyDefinition> synergies(MinecraftServer server) {
		return server.reloadableRegistries().lookup().lookupOrThrow(SYNERGY_KEY);
	}

	public static Optional<AugmentDefinition> get(MinecraftServer server, Identifier id) {
		return lookup(server).get(ResourceKey.create(KEY, id)).map(Holder::value);
	}
}
