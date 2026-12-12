package com.mayhem.augment;

import com.mayhem.Mayhem;
import com.mayhem.augment.effect.RegistryFilter;
import com.mayhem.game.GameState;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.event.registry.DynamicRegistries;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 광석별 증강 경험치: 데이터팩 {@code data/<ns>/mayhem/ore_xp/<id>.json} ({@code blocks}: "#ns:tag" 또는 "ns:id",
 * {@code xp}). 블록 id로 적은 항목이 태그 항목보다 우선하고, 같은 종류끼리는 가장 큰 값. 하나도 맞지 않으면
 * 관리자 값 {@code xp_rules.ore_mined}.
 */
public final class OreXp {
	public record Entry(RegistryFilter blocks, int xp) {
		public static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				RegistryFilter.CODEC.fieldOf("blocks").forGetter(Entry::blocks),
				Codec.intRange(0, 10_000).fieldOf("xp").forGetter(Entry::xp)
		).apply(instance, Entry::new));
	}

	public static final ResourceKey<Registry<Entry>> KEY = ResourceKey.createRegistryKey(Mayhem.id("ore_xp"));

	private OreXp() {
	}

	public static void register() {
		DynamicRegistries.registerReloadable(KEY, Entry.CODEC);
	}

	public static int xp(MinecraftServer server, BlockState state) {
		int byId = -1;
		int byTag = -1;
		for (Entry entry : server.reloadableRegistries().lookup().lookupOrThrow(KEY).listElements()
				.map(net.minecraft.core.Holder::value).toList()) {
			if (!entry.blocks().matches(state)) {
				continue;
			}
			if (entry.blocks().tag()) {
				byTag = Math.max(byTag, entry.xp());
			} else {
				byId = Math.max(byId, entry.xp());
			}
		}
		return byId >= 0 ? byId : byTag >= 0 ? byTag : GameState.get(server).xpRules().oreMined();
	}
}
