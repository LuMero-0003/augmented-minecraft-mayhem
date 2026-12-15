package com.mayhem.pet;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.AugmentMarks;
import com.mayhem.augment.ModAttributes;
import com.mayhem.combat.Cleric;
import com.mayhem.combat.NewDamageMods;
import com.mayhem.combat.Targets;
import com.mayhem.combat.TimedModifiers;
import com.mayhem.game.GameState;
import com.mayhem.mixin.MobAccessor;
import com.mayhem.music.Musician;
import com.mayhem.skill.SkillService;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 임시 소환수·처치 효과(2026-12-14). 임시 소환수는 Companion 표식 kind {@value #KIND}(주인 무기·스킬이 맞히지 않음, 처치는 주인 몫)이고
 * 저장되지 않는다(관리 목록에 없는 표식 개체는 로드 시 지움).
 * <ul>
 * <li>{@code undead_legion}(일어나라): 좀비·스켈레톤을 처치하면 {@link #UNDEAD_CHANCE} 확률로 같은 몹을 30초 동안 아군으로 일으킨다.</li>
 * <li>{@code wolf_pack}(늑대 무리): 처치마다 30초 동안 늑대 1마리(동시에 값만큼).</li>
 * <li>{@code time_thief}(시간 도둑): 처치마다 보유 액티브 남은 재사용 대기 −값초. {@code trophy_hunt}: 종류별 처치 수 기록.</li>
 * <li>{@code requiem}(진혼곡): 붐박스 재생 중 처치하면 16칸 안 아군 회복. {@code musician_attack_speed}(디스코): 재생 중 아군 공격 속도 +.</li>
 * <li>박쥐 정찰병: 내 박쥐 주변 12칸의 적을 나에게만 발광.</li>
 * </ul>
 */
public final class Minions {
	public static final String KIND = "minion";
	public static final int LIFETIME = 600;
	public static final double UNDEAD_CHANCE = 0.2;
	public static final double BAT_SIGHT = 12;
	private static final java.util.Set<UUID> ACTIVE = ServerMemory.set();
	private static final Map<UUID, Integer> EXPIRES = ServerMemory.map();
	private static final Map<UUID, UUID> OWNER = ServerMemory.map();
	private static boolean summoning;

	private Minions() {
	}

	public static void register() {
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			if (killer instanceof ServerPlayer player && killed != player) {
				onKill(level, player, killed);
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			Companion companion = Companion.of(entity);
			if (companion != null && KIND.equals(companion.kind()) && !summoning && !ACTIVE.contains(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Minions::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (ServerLevel level : server.getAllLevels()) {
				for (UUID id : ACTIVE) {
					Entity e = level.getEntity(id);
					if (e != null) {
						e.discard();
					}
				}
			}
			ACTIVE.clear();
			EXPIRES.clear();
			OWNER.clear();
		});
	}

	private static void onKill(ServerLevel level, ServerPlayer player, LivingEntity killed) {
		if (!GameState.get(level.getServer()).allowsSkills()) {
			return;
		}
		double thief = ModAttributes.value(player, ModAttributes.TIME_THIEF);
		if (thief > 0) {
			SkillService.reduceActiveCooldowns(player, (int) Math.round(thief * 20));
		}
		if (ModAttributes.value(player, ModAttributes.TROPHY_HUNT) > 0) {
			AugmentMarks.add(player, NewDamageMods.trophyKey(killed), 1);
		}
		double requiem = ModAttributes.value(player, ModAttributes.REQUIEM);
		if (requiem > 0 && Musician.isPlaying(player)) {
			for (LivingEntity ally : Cleric.allies(player, Musician.RANGE)) {
				Cleric.heal(player, ally, (float) requiem);
			}
			level.sendParticles(ParticleTypes.NOTE, player.getX(), player.getY() + 2.2, player.getZ(), 6, 0.6, 0.3, 0.6, 1);
		}
		if (ModAttributes.value(player, ModAttributes.UNDEAD_LEGION) > 0 && Companion.of(killed) == null
				&& (killed.is(EntityTypeTags.ZOMBIES) || killed.is(EntityTypeTags.SKELETONS))
				&& player.getRandom().nextDouble() < UNDEAD_CHANCE && killed.getType().create(level, EntitySpawnReason.MOB_SUMMONED)
						instanceof Mob raised) {
			if (raised.getType() == EntityTypes.SKELETON || raised.getType() == EntityTypes.STRAY || raised.getType() == EntityTypes.BOGGED) {
				raised.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
			}
			raised.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				raised.setDropChance(slot, 0F);
			}
			spawn(player, raised, killed);
			level.sendParticles(ParticleTypes.SOUL, killed.getX(), killed.getY() + 1, killed.getZ(), 20, 0.4, 0.6, 0.4, 0.02);
			player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("mayhem.minion.raised"), true);
		}
		int pack = (int) ModAttributes.value(player, ModAttributes.WOLF_PACK);
		if (pack > 0 && count(player.getUUID(), "wolf") < pack) {
			Wolf wolf = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
			if (wolf != null) {
				wolf.tame(player);
				wolf.setOrderedToSit(false);
				// 색 변종 무작위(2026-12-14): 소환(MOB_SUMMONED)은 생물군계 변종 선택을 거치지 않아 늘 기본 늑대였다
				level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.WOLF_VARIANT)
						.getRandom(level.getRandom())
						.ifPresent(variant -> wolf.setComponent(net.minecraft.core.component.DataComponents.WOLF_VARIANT, variant));
				spawn(player, wolf, killed);
			}
		}
	}

	private static int count(UUID owner, String type) {
		int n = 0;
		for (Map.Entry<UUID, UUID> e : OWNER.entrySet()) {
			if (e.getValue().equals(owner) && type.equals(TYPE.get(e.getKey()))) {
				n++;
			}
		}
		return n;
	}

	private static final Map<UUID, String> TYPE = ServerMemory.map();

	private static void spawn(ServerPlayer owner, Mob mob, LivingEntity at) {
		mob.snapTo(at.getX(), at.getY(), at.getZ(), at.getYRot(), 0);
		mob.setAttached(Companion.ATTACHMENT, new Companion(owner.getUUID(), KIND));
		var targets = ((MobAccessor) mob).mayhem$targetSelector();
		targets.removeAllGoals(goal -> !(mob instanceof Wolf));
		targets.addGoal(1, new Companions.EnemyTargetGoal(mob));
		TamerBonus.apply(owner.level().getServer(), mob);
		mob.setHealth(mob.getMaxHealth());
		summoning = true;
		try {
			owner.level().addFreshEntity(mob);
		} finally {
			summoning = false;
		}
		ACTIVE.add(mob.getUUID());
		OWNER.put(mob.getUUID(), owner.getUUID());
		TYPE.put(mob.getUUID(), mob instanceof Wolf ? "wolf" : "undead");
		EXPIRES.put(mob.getUUID(), owner.level().getServer().getTickCount() + LIFETIME);
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (Iterator<UUID> it = ACTIVE.iterator(); it.hasNext();) {
			UUID id = it.next();
			Entity entity = find(server, id);
			ServerPlayer owner = server.getPlayerList().getPlayer(OWNER.get(id));
			if (entity == null || !entity.isAlive() || owner == null || now >= EXPIRES.getOrDefault(id, 0)
					|| entity.level() != owner.level()) {
				if (entity != null && entity.isAlive()) {
					((ServerLevel) entity.level()).sendParticles(ParticleTypes.POOF, entity.getX(), entity.getY() + 0.5, entity.getZ(), 10, 0.3,
							0.3, 0.3, 0.02);
					entity.discard();
				}
				it.remove();
				EXPIRES.remove(id);
				OWNER.remove(id);
				TYPE.remove(id);
				continue;
			}
			Mob mob = (Mob) entity;
			if (now % 10 == 0) {
				LivingEntity wanted = owner.getLastHurtMob();
				if (mob.getTarget() == null && wanted != null && wanted.isAlive() && wanted != mob && Targets.canHit(owner, wanted)
						&& wanted.distanceToSqr(mob) < 24 * 24) {
					mob.setTarget(wanted);
				}
				if (mob.getTarget() == null && mob.distanceTo(owner) > 8) {
					mob.getNavigation().moveTo(owner, 1.2);
				}
				if (mob.distanceTo(owner) > Companions.LEASH) {
					mob.teleportTo(owner.getX(), owner.getY(), owner.getZ());
				}
			}
		}
		if (now % 20 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			disco(player);
			batScouts(player);
		}
	}

	private static Entity find(MinecraftServer server, UUID id) {
		for (ServerLevel level : server.getAllLevels()) {
			Entity entity = level.getEntity(id);
			if (entity != null) {
				return entity;
			}
		}
		return null;
	}

	private static void disco(ServerPlayer player) {
		double bonus = ModAttributes.value(player, ModAttributes.MUSICIAN_ATTACK_SPEED);
		if (bonus <= 0 || !Musician.isPlaying(player)) {
			return;
		}
		for (LivingEntity ally : Cleric.allies(player, Musician.RANGE)) {
			if (ally.getAttribute(Attributes.ATTACK_SPEED) != null) {
				TimedModifiers.apply(ally, Attributes.ATTACK_SPEED, Mayhem.id("disco"), bonus, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL,
						30);
			}
		}
	}

	private static void batScouts(ServerPlayer player) {
		if (player.getAttribute(Companions.Kind.BAT.attribute) == null || player.getAttributeValue(Companions.Kind.BAT.attribute) <= 0) {
			return;
		}
		boolean battleRoyale = GameState.get(player.level().getServer()).battleRoyale();
		for (Bat bat : player.level().getEntitiesOfClass(Bat.class, player.getBoundingBox().inflate(Companions.LEASH),
				b -> Companion.of(b) != null && player.getUUID().equals(Companion.of(b).owner()))) {
			for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, bat.getBoundingBox().inflate(BAT_SIGHT),
					e -> (e instanceof Enemy || battleRoyale && e instanceof Player) && Targets.canHit(player, e))) {
				com.mayhem.stealth.Scout.mark(player, e, 30);
			}
		}
	}
}
