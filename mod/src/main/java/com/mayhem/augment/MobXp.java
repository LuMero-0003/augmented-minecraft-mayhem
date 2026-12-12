package com.mayhem.augment;

import com.mayhem.Mayhem;
import com.mayhem.augment.effect.RegistryFilter;
import com.mayhem.game.GameState;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.registry.DynamicRegistries;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;

/**
 * 몹 처치 증강 경험치(처치 난이도 = 기본 최대 체력 비례).
 * 적대 몹 = 최대 체력 / 20 × {@code xp_rules.hostile_kill}, 평화·중립 몹 = 같은 식 × {@code passive_kill}이고
 * 자연 스폰(자연·청크 생성·구조물)만 준다: 번식·스폰알·생성기·소환(마을 철 골렘 등)으로 무한히 얻지 못하게.
 * 최소 1(배율이 0이면 0). 데이터팩 {@code data/<ns>/mayhem/mob_xp/<id>.json}({@code entities}, {@code xp})이
 * 맞으면 공식 대신 그 값(개별 id가 태그보다 우선). 강화 몹 보너스는 AugmentXpSources가 따로 더한다.
 */
public final class MobXp {
	public record Entry(RegistryFilter entities, int xp) {
		public static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				RegistryFilter.CODEC.fieldOf("entities").forGetter(Entry::entities),
				Codec.intRange(0, 10_000).fieldOf("xp").forGetter(Entry::xp)
		).apply(instance, Entry::new));
	}

	public static final ResourceKey<Registry<Entry>> KEY = ResourceKey.createRegistryKey(Mayhem.id("mob_xp"));

	/** 자연 스폰 표식(평화·중립 몹 경험치 조건). 저장되므로 다시 불러온 몹도 유지된다. */
	public static final AttachmentType<Boolean> NATURAL = AttachmentRegistry.<Boolean>builder()
			.persistent(Codec.BOOL).buildAndRegister(Mayhem.id("natural_spawn"));

	private static final Set<EntitySpawnReason> NATURAL_REASONS = Set.of(
			EntitySpawnReason.NATURAL, EntitySpawnReason.CHUNK_GENERATION, EntitySpawnReason.STRUCTURE);

	private MobXp() {
	}

	public static void register() {
		DynamicRegistries.registerReloadable(KEY, Entry.CODEC);
	}

	/** Mob.finalizeSpawn 뒤(MobSpawnMixin). */
	public static void onSpawn(Mob mob, EntitySpawnReason reason) {
		if (NATURAL_REASONS.contains(reason)) {
			mob.setAttached(NATURAL, true);
		}
	}

	public static boolean hostile(Mob mob) {
		return mob instanceof Enemy;
	}

	/** 처치 경험치(강화 보너스 제외). 경험치를 주지 않는 몹이면 0. */
	public static int xp(MinecraftServer server, Mob mob) {
		boolean hostile = hostile(mob);
		if (!hostile && !Boolean.TRUE.equals(mob.getAttached(NATURAL))) {
			return 0;
		}
		int byId = -1;
		int byTag = -1;
		for (Entry entry : server.reloadableRegistries().lookup().lookupOrThrow(KEY).listElements()
				.map(Holder::value).toList()) {
			if (!entry.entities().matches(mob.getType())) {
				continue;
			}
			if (entry.entities().tag()) {
				byTag = Math.max(byTag, entry.xp());
			} else {
				byId = Math.max(byId, entry.xp());
			}
		}
		if (byId >= 0 || byTag >= 0) {
			return byId >= 0 ? byId : byTag;
		}
		XpRules rules = GameState.get(server).xpRules();
		int rate = hostile ? rules.hostileKill() : rules.passiveKill();
		return formula(mob.getAttributeBaseValue(Attributes.MAX_HEALTH), rate);
	}

	/** 최대 체력 20(좀비)일 때 rate. 최소 1, rate 0이면 0. */
	public static int formula(double maxHealth, int rate) {
		if (rate <= 0) {
			return 0;
		}
		return Math.max(1, (int) Math.round(maxHealth / 20.0 * rate));
	}
}
