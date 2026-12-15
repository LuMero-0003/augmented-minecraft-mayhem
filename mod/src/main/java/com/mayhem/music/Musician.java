package com.mayhem.music;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.ModAttributes;
import com.mayhem.game.GameState;
import com.mayhem.item.ModItems;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxSong;
import org.jspecify.annotations.Nullable;

/**
 * 붐박스 재생과 음악가 시너지.
 * <ul>
 * <li>재생: 들고 있는 플레이어를 따라가는 음반 소리(바닐라 엔티티 소리, 범위는 주크박스와 같은 음량 4), 끝나면 멈춘다.
 * 음반 목록 = 주크박스 노래 레지스트리에서 태그 {@code mayhem:boombox_excluded}(음악이 아닌 11·13)를 뺀 id 순.</li>
 * <li>음악가(재생 중인 플레이어의 속성, {@link #RANGE}칸, 게임 중에만): {@code musician_speed} 아군 이동 속도 배율 +,
 * {@code musician_heal} 5초마다 아군 회복, {@code musician_debuff} 적대 몹 공격력 배율 −,
 * {@code musician_weaken}(배틀로얄) 적 플레이어 나약함 I. 아군 = 본인 + (배틀로얄이 아니면) 다른 플레이어.</li>
 * </ul>
 */
public final class Musician {
	public static final TagKey<JukeboxSong> EXCLUDED = TagKey.create(Registries.JUKEBOX_SONG, Mayhem.id("boombox_excluded"));
	public static final double RANGE = 16;
	public static final float VOLUME = 4F;
	public static final int HEAL_INTERVAL = 100;
	private static final net.minecraft.resources.Identifier SPEED_MODIFIER = Mayhem.id("musician_speed");
	private static final net.minecraft.resources.Identifier DEBUFF_MODIFIER = Mayhem.id("musician_debuff");

	private record Playing(Holder<JukeboxSong> song, long endTick) {
	}

	private static final Map<UUID, Playing> PLAYING = ServerMemory.map();
	private static final Set<LivingEntity> DEBUFFED = java.util.Collections.newSetFromMap(new WeakHashMap<>());

	private Musician() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(BoomboxPayload.TYPE, BoomboxPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(BoomboxPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			ItemStack stack = player.getMainHandItem();
			if (stack.is(ModItems.BOOMBOX) && player.isShiftKeyDown()) {
				change(player, stack, -1);
			} else {
				Mayhem.LOGGER.debug("Rejected boombox previous from {}", player.getPlainTextName());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Musician::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> stop(handler.player, false));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				stop(player, false);
			}
		});
	}

	/** 자장가 {@code mayhem:lullaby}(반경): 음악을 트는 동안 그 안의 적대 몹은 이 플레이어를 대상으로 잡지 않는다 */
	public static boolean lullaby(net.minecraft.world.entity.Mob mob, net.minecraft.world.entity.LivingEntity target) {
		if (!(target instanceof ServerPlayer player) || !(mob instanceof net.minecraft.world.entity.monster.Enemy)) {
			return false;
		}
		double radius = com.mayhem.augment.ModAttributes.value(player, com.mayhem.augment.ModAttributes.LULLABY);
		return radius > 0 && mob.distanceToSqr(player) <= radius * radius && isPlaying(player);
	}

	public static boolean isPlaying(ServerPlayer player) {
		return PLAYING.containsKey(player.getUUID());
	}

	/** 주크박스 노래 목록(제외 태그 빼고 id 순) */
	public static List<Holder.Reference<JukeboxSong>> songs(MinecraftServer server) {
		return server.registryAccess().lookupOrThrow(Registries.JUKEBOX_SONG).listElements()
				.filter(holder -> !holder.is(EXCLUDED))
				.sorted(Comparator.comparing(holder -> holder.key().identifier().toString()))
				.toList();
	}

	private static @Nullable Holder<JukeboxSong> current(ServerPlayer player, ItemStack stack) {
		List<Holder.Reference<JukeboxSong>> songs = songs(player.level().getServer());
		if (songs.isEmpty()) {
			return null;
		}
		int index = Math.floorMod(stack.getOrDefault(ModItems.BOOMBOX_TRACK, 0), songs.size());
		return songs.get(index);
	}

	public static void toggle(ServerPlayer player, ItemStack stack) {
		if (isPlaying(player)) {
			stop(player, true);
			return;
		}
		play(player, current(player, stack));
	}

	/** 음반을 delta만큼 넘긴다. 재생 중이면 새 음반을 바로 튼다. */
	public static void change(ServerPlayer player, ItemStack stack, int delta) {
		List<Holder.Reference<JukeboxSong>> songs = songs(player.level().getServer());
		if (songs.isEmpty()) {
			return;
		}
		int index = Math.floorMod(stack.getOrDefault(ModItems.BOOMBOX_TRACK, 0) + delta, songs.size());
		stack.set(ModItems.BOOMBOX_TRACK, index);
		Holder<JukeboxSong> song = songs.get(index);
		if (isPlaying(player)) {
			stop(player, false);
			play(player, song);
		} else {
			player.sendSystemMessage(Component.translatable("mayhem.boombox.selected", song.value().description()), true);
		}
	}

	private static void play(ServerPlayer player, @Nullable Holder<JukeboxSong> song) {
		if (song == null) {
			return;
		}
		player.level().playSound(null, player, song.value().soundEvent(), SoundSource.RECORDS, VOLUME, 1F);
		PLAYING.put(player.getUUID(), new Playing(song, player.level().getServer().getTickCount() + song.value().lengthInTicks()));
		player.sendSystemMessage(Component.translatable("mayhem.boombox.playing", song.value().description()), true);
	}

	public static void stop(ServerPlayer player, boolean message) {
		Playing playing = PLAYING.remove(player.getUUID());
		if (playing == null) {
			return;
		}
		var packet = new ClientboundStopSoundPacket(playing.song().value().soundEvent().value().location(), SoundSource.RECORDS);
		for (ServerPlayer other : player.level().players()) {
			other.connection.send(packet);
		}
		if (message) {
			player.sendSystemMessage(Component.translatable("mayhem.boombox.stopped"), true);
		}
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (!PLAYING.isEmpty()) {
			for (UUID id : List.copyOf(PLAYING.keySet())) {
				ServerPlayer player = server.getPlayerList().getPlayer(id);
				if (player != null && now >= PLAYING.get(id).endTick()) {
					stop(player, false);
				}
			}
		}
		if (now % 20 == 0) {
			applyEffects(server, now);
		}
	}

	private static void applyEffects(MinecraftServer server, int now) {
		GameState state = GameState.get(server);
		boolean active = state.allowsSkills();
		boolean battleRoyale = state.battleRoyale();
		Map<ServerPlayer, Double> speed = new HashMap<>();
		Set<LivingEntity> debuffed = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
		Map<LivingEntity, Double> debuffAmount = new HashMap<>();
		for (ServerPlayer musician : server.getPlayerList().getPlayers()) {
			if (!active || !isPlaying(musician) || musician.isSpectator()) {
				continue;
			}
			musician.level().sendParticles(ParticleTypes.NOTE, musician.getX(), musician.getY() + 2.2, musician.getZ(), 1,
					0.3, 0.1, 0.3, 1);
			double speedValue = ModAttributes.value(musician, ModAttributes.MUSICIAN_SPEED);
			double heal = ModAttributes.value(musician, ModAttributes.MUSICIAN_HEAL);
			double debuff = ModAttributes.value(musician, ModAttributes.MUSICIAN_DEBUFF);
			boolean weaken = battleRoyale && ModAttributes.value(musician, ModAttributes.MUSICIAN_WEAKEN) > 0;
			for (ServerPlayer other : musician.level().players()) {
				if (other.isSpectator() || other.distanceToSqr(musician) > RANGE * RANGE) {
					continue;
				}
				// 2026-12-14: 배틀로얄 팀전에서는 팀원도 아군
				boolean ally = other == musician || !battleRoyale || com.mayhem.game.BrTeams.teammates(musician, other);
				if (ally) {
					if (speedValue > 0) {
						speed.merge(other, speedValue, Math::max);
					}
					if (heal > 0 && now % HEAL_INTERVAL == 0 && other.getHealth() < other.getMaxHealth()) {
						other.heal((float) heal);
						other.level().sendParticles(ParticleTypes.HEART, other.getX(), other.getY() + 1.8, other.getZ(), 1,
								0.2, 0.1, 0.2, 0);
					}
				} else if (weaken) {
					other.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40, 0, true, true), musician);
				}
			}
			if (debuff > 0) {
				for (Mob mob : musician.level().getEntitiesOfClass(Mob.class, musician.getBoundingBox().inflate(RANGE),
						mob -> mob instanceof Enemy && mob.isAlive())) {
					debuffed.add(mob);
					debuffAmount.merge(mob, debuff, Math::max);
				}
			}
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			setModifier(player, Attributes.MOVEMENT_SPEED, SPEED_MODIFIER, speed.getOrDefault(player, 0.0),
					AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		}
		for (LivingEntity old : List.copyOf(DEBUFFED)) {
			if (!debuffed.contains(old)) {
				setModifier(old, Attributes.ATTACK_DAMAGE, DEBUFF_MODIFIER, 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
				DEBUFFED.remove(old);
			}
		}
		for (Map.Entry<LivingEntity, Double> entry : debuffAmount.entrySet()) {
			setModifier(entry.getKey(), Attributes.ATTACK_DAMAGE, DEBUFF_MODIFIER, -entry.getValue(),
					AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			DEBUFFED.add(entry.getKey());
		}
	}

	private static void setModifier(LivingEntity entity, Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute,
			net.minecraft.resources.Identifier id, double amount, AttributeModifier.Operation operation) {
		AttributeInstance instance = entity.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		AttributeModifier current = instance.getModifier(id);
		if (amount == 0) {
			if (current != null) {
				instance.removeModifier(id);
			}
		} else if (current == null || current.amount() != amount) {
			instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
		}
	}
}
