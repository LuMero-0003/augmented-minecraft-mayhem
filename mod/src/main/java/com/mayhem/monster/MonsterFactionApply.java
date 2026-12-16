package com.mayhem.monster;

import com.mayhem.Mayhem;
import com.mayhem.augment.effect.AttributeEffect;
import com.mayhem.augment.effect.AugmentEffect;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;

/**
 * 몬스터 진영 증강을 몹에 맞춘다(서버 전용). 몹에는 그룹과 진영 버전만 표식으로 남기고, 효과는 진영 상태에서 계산한다.
 * 스폰·엔티티 로드·뽑기 직후에 맞추므로 이미 돌아다니는 몹에도 바로 반영된다.
 * 모디파이어는 영구로 붙여 저장·재접속 때 체력이 줄지 않게 하고, 맞출 때마다 같은 id를 지우고 다시 붙여 중복을 막는다.
 */
public final class MonsterFactionApply {
	public record Mark(Identifier group, int version) {
		public static final Codec<Mark> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Identifier.CODEC.fieldOf("group").forGetter(Mark::group),
				Codec.INT.fieldOf("version").forGetter(Mark::version)
		).apply(instance, Mark::new));
	}

	public static final AttachmentType<Mark> MARK = AttachmentRegistry.<Mark>builder()
			.persistent(Mark.CODEC)
			.buildAndRegister(Mayhem.id("monster_faction_mark"));

	public static final Identifier FORGE_MODIFIER = Mayhem.id("monster_forge");

	private MonsterFactionApply() {
	}

	public static void register() {
		// /reload로 증강·그룹 정의가 바뀌면 로드된 몹을 새 정의로 다시 맞춘다
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
			if (success) {
				syncLoaded(server);
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && (eligible(mob) || isMember(mob) || mob.hasAttached(MonsterAugments.APPLIED))) {
				MonsterFaction faction = MonsterDraft.active(level.getServer()) ? MonsterFaction.get(level.getServer()) : null;
				Mark mark = mob.getAttached(MARK);
				boolean legacy = mob.hasAttached(MonsterAugments.APPLIED);
				// 진영이 꺼진 상황에서 표식 없는 몹은 이미 깨끗하다
				boolean stale = faction == null ? mark != null : mark == null || mark.version() != faction.version();
				if (legacy || stale) {
					sync(mob);
				}
			}
		});
	}

	/** 진영 효과를 받는 몹: 적대 몹. 보스와 플레이어의 소환수(해골 기사·벡스·일어나라)는 제외. */
	public static boolean eligible(Mob mob) {
		return mob instanceof Enemy && com.mayhem.pet.TamerBonus.owner(mob) == null
				&& !mob.getType().builtInRegistryHolder().is(MonsterAugments.EXCLUDED);
	}

	public static boolean isMember(Mob mob) {
		return mob.hasAttached(MARK);
	}

	/** 같은 그룹의 진영 몹인지(아군 스킬 대상: 다른 그룹 몹은 돕지 않는다, 2026-12-14). */
	public static boolean sameGroup(Mob a, Mob b) {
		Mark x = a.getAttached(MARK);
		Mark y = b.getAttached(MARK);
		return x != null && y != null && x.group().equals(y.group());
	}

	/** 이 몹이 가진 진영 증강(공용 + 그룹, 정예 추가분 포함). */
	public static List<Identifier> augments(Mob mob) {
		Mark mark = mob.getAttached(MARK);
		MinecraftServer server = mob.level().getServer();
		if (mark == null || server == null) {
			return List.of();
		}
		MonsterFaction faction = MonsterFaction.get(server);
		List<Identifier> out = new ArrayList<>(faction.owned(MonsterGroup.ALL));
		if (!mark.group().equals(MonsterGroup.ALL)) {
			out.addAll(faction.owned(mark.group()));
		}
		Elites.Elite elite = mob.getAttached(Elites.ELITE);
		if (elite != null) {
			elite.extra().stream().filter(id -> !out.contains(id)).forEach(out::add);
		}
		return out;
	}

	public static int forgeStacks(Mob mob) {
		Mark mark = mob.getAttached(MARK);
		MinecraftServer server = mob.level().getServer();
		if (mark == null || server == null) {
			return 0;
		}
		MonsterFaction faction = MonsterFaction.get(server);
		Elites.Elite elite = mob.getAttached(Elites.ELITE);
		return faction.forge(MonsterGroup.ALL) + (mark.group().equals(MonsterGroup.ALL) ? 0 : faction.forge(mark.group()))
				+ (elite == null ? 0 : elite.forgeExtra());
	}

	public static void syncLoaded(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			for (Entity entity : level.getAllEntities()) {
				if (entity instanceof Mob mob && mob.isAlive()) {
					sync(mob);
				}
			}
		}
	}

	/** 진영 상태에 맞게 표식·모디파이어를 다시 붙인다. 진영이 꺼진 상황이면 모두 뗀다. */
	public static void sync(Mob mob) {
		MinecraftServer server = mob.level().getServer();
		// 구조물 몹은 월드 생성 스레드에서 finalizeSpawn될 수 있다: 그때는 엔티티 로드(서버 스레드)에서 맞춘다
		if (server == null || !server.isSameThread()) {
			return;
		}
		float before = mob.getMaxHealth();
		float ratio = before > 0 ? mob.getHealth() / before : 1;
		cleanLegacy(mob);
		removeModifiers(server, mob);
		if (!eligible(mob) || !MonsterDraft.active(server)) {
			mob.removeAttached(MARK);
		} else {
			MonsterFaction faction = MonsterFaction.get(server);
			Elites.Elite elite = mob.getAttached(Elites.ELITE);
			Identifier group = elite != null ? elite.group() : MonsterGroup.groupOf(server, mob.getType()).orElse(MonsterGroup.ALL);
			mob.setAttached(MARK, new Mark(group, faction.version()));
			for (Identifier id : augments(mob)) {
				MonsterAugments.lookup(server).get(net.minecraft.resources.ResourceKey.create(MonsterAugments.KEY, id))
						.map(Holder::value).ifPresent(def -> addModifiers(mob, id, def.effects()));
			}
			int forge = forgeStacks(mob);
			if (forge > 0) {
				MonsterRules rules = com.mayhem.game.GameState.get(server).monsterRules();
				add(mob, Attributes.MAX_HEALTH, new AttributeModifier(FORGE_MODIFIER, rules.forgeHealth() * forge,
						AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
				add(mob, Attributes.ATTACK_DAMAGE, new AttributeModifier(FORGE_MODIFIER, rules.forgeDamage() * forge,
						AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
			}
			if (elite != null) {
				Elites.applyStats(mob, com.mayhem.game.GameState.get(server).monsterRules());
			}
		}
		if (mob.getMaxHealth() != before) {
			mob.setHealth(Math.max(1F, ratio * mob.getMaxHealth()));
		}
	}

	public static Identifier modifierId(Identifier augment, int index) {
		return Mayhem.id("monster/" + augment.getNamespace() + "/" + augment.getPath() + "/" + index);
	}

	private static void addModifiers(Mob mob, Identifier augment, List<AugmentEffect> effects) {
		for (int i = 0; i < effects.size(); i++) {
			if (effects.get(i) instanceof AttributeEffect attribute) {
				add(mob, attribute.attribute(), new AttributeModifier(modifierId(augment, i), attribute.amount(),
						attribute.operation()));
			}
		}
	}

	private static void add(Mob mob, Holder<Attribute> attribute, AttributeModifier modifier) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null) {
			instance.addOrReplacePermanentModifier(modifier);
		}
	}

	/**
	 * 진영 모디파이어(mayhem:monster/...)와 단련 id를 모든 속성에서 뗀다. 지금 정의에 없는 id(데이터팩에서 지워지거나
	 * 효과 순서가 바뀐 증강, 0.18 이하의 영구 강화)도 함께 지운다.
	 */
	private static void removeModifiers(MinecraftServer server, Mob mob) {
		net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE.listElements().forEach(attribute -> {
			AttributeInstance instance = mob.getAttribute(attribute);
			if (instance == null) {
				return;
			}
			for (AttributeModifier modifier : List.copyOf(instance.getModifiers())) {
				Identifier id = modifier.id();
				if (id.equals(FORGE_MODIFIER) || id.getNamespace().equals(Mayhem.MOD_ID) && id.getPath().startsWith("monster/")) {
					instance.removeModifier(id);
				}
			}
		});
		Elites.removeStats(mob);
	}

	/** 0.18 이하의 몹별 강화 기록·★ 이름을 지운다(모디파이어는 removeModifiers가 같은 id로 뗀다). */
	private static void cleanLegacy(Mob mob) {
		if (!mob.hasAttached(MonsterAugments.APPLIED)) {
			return;
		}
		mob.removeAttached(MonsterAugments.APPLIED);
		if (mob.hasCustomName() && mob.getCustomName().getString().startsWith("★")) {
			mob.setCustomName(null);
		}
	}
}
