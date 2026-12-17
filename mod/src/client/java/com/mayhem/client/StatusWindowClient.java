package com.mayhem.client;

import com.mayhem.augment.ModAttributes;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 상태창!(치트, 2026-12-12): 속성 {@code mayhem:status_window} &gt; 0이면 커서(조준선) 근처 대상의 현재 체력·방어력(+방어 강도)을
 * 머리 위에 글자로 표시한다. 체력·최대 체력·방어력·방어 강도는 바닐라가 모든 생명체에 대해 클라이언트로 동기화하는 값이라
 * 서버 패킷이 필요 없다. 배틀로얄 추가 효과: 전투 중 한 번 띄운 대상은 전투가 끝날 때까지 계속 표시.
 * 자기 소환수·길들인 동물은 증강 없이도 조준선 근처에 있을 때, 전투 중에는 항상 보인다(2026-12-17).
 * 무엇을 어떤 글자로 띄울지는 tick마다({@link #tick}), 그리기는 프레임마다 보간 위치에({@link #render}) 한다.
 */
public final class StatusWindowClient {
	/** 조준선에서 이 각도 안·이 거리 안의 대상 중 가장 가까운 각도. */
	private static final double MAX_ANGLE_COS = Math.cos(Math.toRadians(6));
	private static final double RANGE = 32;
	private static final int HEALTH_COLOR = 0xFFFF5555;
	private static final int ARMOR_COLOR = 0xFFC8D2DC;
	private static final float SCALE = 0.3F;
	/** 배틀로얄 전투 중 고정한 대상(엔티티 id). 전투가 끝나면 비운다. */
	private static final Set<Integer> PINNED = new LinkedHashSet<>();
	private static final int ATTACK_COLOR = 0xFFFFAA55;
	/** 서버가 보낸 공격력(엔티티 id → 값, combat/StatusAttack). */
	private static java.util.Map<Integer, Float> attack = java.util.Map.of();
	/** 주인에게만 보이는 상태창 대상(자기 소환수·길들인 동물). */
	private static Set<Integer> pets = Set.of();

	/** 지금 띄울 상태창(글자는 tick마다 만든다) */
	private record Window(LivingEntity entity, String health, String armor, @Nullable String attack) {
	}

	private static java.util.List<Window> windows = java.util.List.of();

	public static void apply(com.mayhem.network.StatusAttackPayload payload) {
		java.util.Map<Integer, Float> map = new java.util.HashMap<>();
		for (int i = 0; i < payload.ids().size() && i < payload.attack().size(); i++) {
			map.put(payload.ids().get(i), payload.attack().get(i));
		}
		attack = map;
		pets = Set.copyOf(payload.pets());
	}

	private StatusWindowClient() {
	}

	public static void tick(Minecraft minecraft) {
		windows = java.util.List.of();
		var player = minecraft.player;
		if (player == null || minecraft.level == null) {
			PINNED.clear();
			return;
		}
		boolean window = ModAttributes.value(player, ModAttributes.STATUS_WINDOW) > 0;
		if (!window) {
			PINNED.clear();
		}
		boolean combat = ClientSkillState.inCombat();
		LivingEntity target = window ? aimed(minecraft, e -> true) : null;
		LivingEntity pet = combat || pets.isEmpty() ? null : aimed(minecraft, e -> pets.contains(e.getId()));
		boolean pin = ClientAugmentState.battleRoyale() && combat;
		if (!pin) {
			PINNED.clear();
		} else if (target != null) {
			PINNED.add(target.getId());
		}
		if (target == null && PINNED.isEmpty() && pet == null && (!combat || pets.isEmpty())) {
			return;
		}
		// 같은 대상을 두 번 그리지 않는다(상태창! 대상이 내 동물이어도 한 번)
		Set<Integer> drawn = new java.util.HashSet<>();
		// 타고 있는 동물의 상태창은 시야를 가리므로 그리지 않는다(2026-12-16)
		if (player.getVehicle() != null) {
			drawn.add(player.getVehicle().getId());
		}
		java.util.List<Window> next = new java.util.ArrayList<>();
		if (target != null) {
			next.add(window(target));
			drawn.add(target.getId());
		}
		PINNED.removeIf(id -> {
			if (!(minecraft.level.getEntity(id) instanceof LivingEntity living) || !living.isAlive()) {
				return true;
			}
			if (drawn.add(id)) {
				next.add(window(living));
			}
			return false;
		});
		if (pet != null && drawn.add(pet.getId())) {
			next.add(window(pet));
		}
		if (combat) {
			for (int id : pets) {
				if (minecraft.level.getEntity(id) instanceof LivingEntity own && own.isAlive() && !own.isInvisibleTo(player)
						&& drawn.add(id)) {
					next.add(window(own));
				}
			}
		}
		windows = next;
	}

	/** 지금 상태창이 떠 있는 대상인가(테스트용) */
	public static boolean shows(int entityId) {
		return windows.stream().anyMatch(w -> w.entity().getId() == entityId);
	}

	/** 프레임마다(LevelExtractorStatusWindowMixin): 대상의 보간 위치에 그린다. */
	public static void render() {
		Minecraft minecraft = Minecraft.getInstance();
		if (windows.isEmpty() || minecraft.level == null) {
			return;
		}
		for (Window window : windows) {
			LivingEntity entity = window.entity();
			if (entity.isRemoved() || entity.level() != minecraft.level) {
				continue;
			}
			float partialTick = minecraft.getDeltaTracker()
					.getGameTimeDeltaPartialTick(!minecraft.level.tickRateManager().isEntityFrozen(entity));
			draw(window, entity.getPosition(partialTick));
		}
	}

	/** 조준선이 가리키는 생명체, 없으면 조준선에서 가장 가까운 각도의 보이는 생명체. */
	private static @Nullable LivingEntity aimed(Minecraft minecraft, java.util.function.Predicate<LivingEntity> filter) {
		var player = minecraft.player;
		if (minecraft.crosshairPickEntity instanceof LivingEntity hit && valid(hit, player) && filter.test(hit)) {
			return hit;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		LivingEntity best = null;
		double bestCos = MAX_ANGLE_COS;
		for (LivingEntity entity : minecraft.level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RANGE),
				e -> valid(e, player) && filter.test(e))) {
			Vec3 to = entity.getBoundingBox().getCenter().subtract(eye);
			double distance = to.length();
			if (distance > RANGE || distance < 1.0E-3) {
				continue;
			}
			double cos = to.scale(1 / distance).dot(look);
			if (cos > bestCos && player.hasLineOfSight(entity)) {
				bestCos = cos;
				best = entity;
			}
		}
		return best;
	}

	private static boolean valid(LivingEntity entity, net.minecraft.world.entity.player.Player player) {
		return entity != player && entity != player.getVehicle() && entity.isAlive() && !entity.isSpectator() && !(entity instanceof ArmorStand)
				&& !entity.isInvisibleTo(player);
	}

	private static Window window(LivingEntity entity) {
		Float damage = attack.get(entity.getId());
		return new Window(entity,
				I18n.get("mayhem.status_window.health", number(entity.getHealth() + entity.getAbsorptionAmount()), number(entity.getMaxHealth())),
				I18n.get("mayhem.status_window.armor", number(entity.getArmorValue()), number(entity.getAttributeValue(Attributes.ARMOR_TOUGHNESS))),
				damage == null ? null : I18n.get("mayhem.status_window.attack", number(damage)));
	}

	private static void draw(Window window, Vec3 position) {
		Vec3 top = position.add(0, window.entity().getBbHeight() + 0.75, 0);
		if (window.attack() != null) {
			Gizmos.billboardText(window.attack(), top.add(0, 0.5, 0), TextGizmo.Style.forColorAndCentered(ATTACK_COLOR).withScale(SCALE))
					.setAlwaysOnTop();
		}
		Gizmos.billboardText(window.health(), top.add(0, 0.25, 0), TextGizmo.Style.forColorAndCentered(HEALTH_COLOR).withScale(SCALE))
				.setAlwaysOnTop();
		Gizmos.billboardText(window.armor(), top, TextGizmo.Style.forColorAndCentered(ARMOR_COLOR).withScale(SCALE)).setAlwaysOnTop();
	}

	/** 소수점 한 자리(정수면 정수만). */
	private static String number(double value) {
		double rounded = Math.round(value * 10) / 10.0;
		return rounded == Math.rint(rounded) ? Long.toString(Math.round(rounded)) : String.format(Locale.ROOT, "%.1f", rounded);
	}
}
