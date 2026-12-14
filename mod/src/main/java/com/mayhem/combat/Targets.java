package com.mayhem.combat;

import com.mayhem.game.ClearService;
import com.mayhem.pet.TamerBonus;
import java.util.Comparator;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

/**
 * 증강 효과·액티브 스킬의 대상 판정(2026-12-13 결정): 모든 생명체를 맞힐 수 있다.
 * 제외: 자신, 관전자, 갑옷 거치대, 크리에이티브 플레이어, PVP가 꺼진 상황의 다른 플레이어,
 * 자신의 소환수·길들인 동물, PVP가 꺼진 상황의 다른 플레이어(아군)의 소환수·길들인 동물.
 * 대상을 하나 고르는 스킬(폭풍 소환·꿀벌·킬 오라)은 {@link #PRIORITY}: 적 플레이어 → 적대 몹 → 평화 몹 → 중립 몹.
 */
public final class Targets {
	private Targets() {
	}

	public static boolean canHit(ServerPlayer attacker, LivingEntity e) {
		if (e == attacker || !e.isAlive() || e.isSpectator() || e instanceof ArmorStand) {
			return false;
		}
		boolean pvp = ClearService.pvpNow(attacker.level().getServer());
		if (e instanceof Player other) {
			return !other.isCreative() && pvp && !com.mayhem.game.BrTeams.teammates(attacker, other);
		}
		UUID owner = TamerBonus.owner(e);
		if (owner != null && (owner.equals(attacker.getUUID()) || !pvp
				|| com.mayhem.game.BrTeams.teammates(attacker.getUUID(), owner, attacker.level().getServer()))) {
			return false;
		}
		return true;
	}

	/** 0 적 플레이어, 1 적대 몹, 2 평화 몹, 3 중립 몹 */
	public static int rank(LivingEntity e) {
		if (e instanceof Player) {
			return 0;
		}
		if (e instanceof Enemy) {
			return 1;
		}
		return e instanceof NeutralMob ? 3 : 2;
	}

	public static final Comparator<LivingEntity> PRIORITY = Comparator.comparingInt(Targets::rank);
}
