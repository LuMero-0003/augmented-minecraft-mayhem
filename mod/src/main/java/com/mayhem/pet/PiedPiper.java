package com.mayhem.pet;

import com.mayhem.ServerMemory;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;

/**
 * 피리 부는 사나이(조련사, 2026-12-13): 뿔피리({@code mayhem:piper_horn})를 불면 {@link #LURE_TICKS} 동안 {@link #LURE_RANGE}칸 안
 * 동물(관리 중이 아닌 {@link Animal})이 연주자에게 다가오고, 그동안 {@link #TAME_RANGE}칸 안에 들어온 동물 중 바닐라에서 길들일 수 있는
 * 것(늑대·고양이·앵무새 등 {@link TamableAnimal}, 말·당나귀·노새·라마 등 {@link AbstractHorse})은 연주자 것으로 길들여진다.
 * 재사용 대기는 유인 시간과 같다(아이템 쿨다운). 상태는 메모리(서버가 멈추면 끝).
 */
public final class PiedPiper {
	public static final double LURE_RANGE = 32;
	public static final double TAME_RANGE = 5;
	public static final int LURE_TICKS = 200;
	private static final int PERIOD = 10;

	private static final Map<UUID, Integer> SONGS = ServerMemory.map();

	private PiedPiper() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(PiedPiper::tick);
	}

	/** 뿔피리 연주 시작(서버). */
	public static void blow(ServerPlayer player) {
		int now = player.level().getServer().getTickCount();
		SONGS.put(player.getUUID(), now + LURE_TICKS);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.GOAT_HORN_SOUND_VARIANTS.getFirst(), SoundSource.PLAYERS, 6F, 1.2F);
		player.level().sendParticles(ParticleTypes.NOTE, player.getX(), player.getY() + 2, player.getZ(), 8, 0.6, 0.3,
				0.6, 1);
		pulse(player);
	}

	public static boolean playing(ServerPlayer player) {
		return SONGS.containsKey(player.getUUID());
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (Iterator<Map.Entry<UUID, Integer>> it = SONGS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Integer> song = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(song.getKey());
			if (player == null || !player.isAlive() || now >= song.getValue()) {
				it.remove();
				continue;
			}
			if (now % PERIOD == 0) {
				pulse(player);
			}
		}
	}

	/** 유인 + 가까이 온 동물 길들이기 */
	private static void pulse(ServerPlayer player) {
		ServerLevel level = player.level();
		for (Animal animal : level.getEntitiesOfClass(Animal.class, player.getBoundingBox().inflate(LURE_RANGE),
				a -> a.isAlive() && a.distanceToSqr(player) <= LURE_RANGE * LURE_RANGE && TamerBonus.owner(a) == null
						&& !a.isVehicle())) {
			if (animal.distanceToSqr(player) <= TAME_RANGE * TAME_RANGE && tame(animal, player)) {
				level.sendParticles(ParticleTypes.HEART, animal.getX(), animal.getY() + animal.getBbHeight(), animal.getZ(),
						5, 0.3, 0.3, 0.3, 0.02);
				continue;
			}
			animal.getNavigation().moveTo(player, 1.2);
			if (level.getRandom().nextInt(4) == 0) {
				level.sendParticles(ParticleTypes.NOTE, animal.getX(), animal.getY() + animal.getBbHeight() + 0.3,
						animal.getZ(), 1, 0, 0, 0, level.getRandom().nextDouble());
			}
		}
	}

	/** @return 이번에 길들였으면 true */
	private static boolean tame(Animal animal, ServerPlayer player) {
		if (animal instanceof TamableAnimal tamable && !tamable.isTame()) {
			tamable.tame(player);
			tamable.getNavigation().stop();
			tamable.setTarget(null);
			return true;
		}
		if (animal instanceof AbstractHorse horse && !horse.isTamed()) {
			return horse.tameWithName(player);
		}
		return false;
	}
}
