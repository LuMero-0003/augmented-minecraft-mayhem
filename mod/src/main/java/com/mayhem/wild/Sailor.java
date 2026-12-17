package com.mayhem.wild;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.ModAttributes;
import com.mayhem.combat.Archery;
import com.mayhem.combat.DualBlades;
import com.mayhem.combat.Targets;
import com.mayhem.game.GameState;
import com.mayhem.item.BoundItems;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 항해사 시너지(2026-12-14). 보트 속도는 mixin/BoatDriverMixin, 삼지창 피해는 combat/NewDamageMods, 난파선 경험치는 AugmentXpSources.
 * <ul>
 * <li>항해사의 삼지창(항해사 3, 사용자 지정 데이터 {@code mayhem_sailor}): 던지면 주인 UUID를 아이템에 적고, 아이템 엔티티가 되면
 * 바로 주인에게 간다(살아 있으면 인벤토리, 죽어 있으면 귀속 보관함 = 부활 뒤 지급, 배틀로얄에서 탈락했으면 사라짐).</li>
 * <li>{@code loyalty_speed}(항해사 4·삼지창 달인): 충성 삼지창이 돌아오는 속도 ×(1 + 값).</li>
 * <li>{@code trident_speed}(항해사 3·5): 던지는 속도 +. {@code trident_charge}(삼지창 달인): 당기는 시간 감소.</li>
 * <li>{@code trident_return}(항해사 5): 돌아오는 삼지창도 지나는 대상마다 1번 같은 피해를 준다.</li>
 * <li>던진 삼지창 피해(2026-12-16, {@link #throwDamage}) = 8 + 던질 때의 공격력 보너스.</li>
 * <li>{@code poseidon}(포세이돈, 값 = 물 감옥 초): 던진 삼지창이 화살의 피해·속도·중력·튕김·유도·빙결 등을 받고({@link Archery#onTridentThrown},
 * 화살 복제는 제외) 맞힌 대상을 물 감옥 II로 만든다({@link com.mayhem.combat.WaterPrison}).</li>
 * </ul>
 */
public final class Sailor {
	public static final String MARK = "mayhem_sailor";
	public static final String OWNER = "mayhem_owner";

	public static final float THROW_DAMAGE = 8F;
	/** 던질 때의 공격력 보너스(삼지창 기본 피해를 뺀 값)와 투사체 피해 배율. 날아가는 동안 무기를 바꿔도 그대로다. */
	private static final AttachmentType<Float> BONUS = AttachmentRegistry.<Float>builder().persistent(Codec.FLOAT)
			.buildAndRegister(Mayhem.id("trident_bonus"));
	private static final AttachmentType<Float> SCALE = AttachmentRegistry.<Float>builder().persistent(Codec.FLOAT)
			.buildAndRegister(Mayhem.id("trident_scale"));

	private static final class Flight {
		final ThrownTrident trident;
		Vec3 last;
		final Set<UUID> hit = new HashSet<>();

		Flight(ThrownTrident trident) {
			this.trident = trident;
			this.last = trident.position();
		}
	}

	private static final List<Flight> TRIDENTS = ServerMemory.list();

	private Sailor() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof ThrownTrident trident && trident.getOwner() instanceof ServerPlayer owner) {
				ItemStack stack = trident.getPickupItemStackOrigin();
				if (isSailorTrident(stack)) {
					CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(OWNER, owner.getUUID().toString()));
				}
				TRIDENTS.add(new Flight(trident));
			} else if (entity instanceof ItemEntity item && isSailorTrident(item.getItem())) {
				deliver(level.getServer(), item);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Sailor::tick);
	}

	/** TridentItemMixin: 던지려면 당겨야 하는 tick(바닐라 10) */
	public static int chargeTicks(LivingEntity entity, int base) {
		double cut = ModAttributes.value(entity, ModAttributes.TRIDENT_CHARGE);
		return cut <= 0 ? base : Math.max(1, (int) Math.ceil(base * (1 - cut) - 1.0E-6));
	}

	/**
	 * TridentItemMixin: 던진 직후(같은 tick이라 공격력에는 아직 손에 있던 삼지창 몫이 들어 있다).
	 * 공격력 보너스 = 공격력 − 주 손 무기 몫(아이템·무기 조건 증강) + 삼지창 조건 증강 − 맨손 1.
	 */
	public static void onThrown(ServerPlayer player, ThrownTrident trident) {
		ItemStack thrown = trident.getPickupItemStackOrigin();
		ItemStack main = player.getUsedItemHand() == InteractionHand.MAIN_HAND ? thrown : player.getMainHandItem();
		var attack = Attributes.ATTACK_DAMAGE;
		// 무기 능력치는 tick마다 반영되므로 실제로 붙어 있을 때만 뺀다
		boolean applied = player.getAttribute(attack).getModifier(Item.BASE_ATTACK_DAMAGE_ID) != null;
		double bonus = player.getAttributeValue(attack) - (applied ? DualBlades.itemDamage(main) : 0)
				- com.mayhem.augment.ScaledEffects.heldBonus(player, attack, main)
				+ com.mayhem.augment.ScaledEffects.heldBonus(player, attack, thrown) - 1;
		trident.setAttached(BONUS, (float) bonus);
		trident.setAttached(SCALE, (float) Archery.onTridentThrown(player, trident));
		double speed = ModAttributes.value(player, ModAttributes.TRIDENT_SPEED);
		if (speed > 0) {
			trident.setDeltaMovement(trident.getDeltaMovement().scale(1 + speed));
		}
		trident.needsSync = true;
	}

	/** ThrownTridentMixin: 바닐라 고정 피해(8) 대신 쓸 피해(인챈트·삼지창 피해 증강은 이 뒤에 더해진다) */
	public static float throwDamage(ThrownTrident trident, float base) {
		Float bonus = trident.getAttached(BONUS);
		Float scale = trident.getAttached(SCALE);
		return Math.max(0F, base + (bonus == null ? 0F : bonus)) * (scale == null ? 1F : scale);
	}

	public static boolean isSailorTrident(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return stack.is(Items.TRIDENT) && data != null && data.copyTag().getBooleanOr(MARK, false);
	}

	private static void deliver(MinecraftServer server, ItemEntity item) {
		ItemStack stack = item.getItem();
		CompoundTag tag = stack.get(DataComponents.CUSTOM_DATA).copyTag();
		UUID owner;
		try {
			owner = UUID.fromString(tag.getStringOr(OWNER, ""));
		} catch (IllegalArgumentException e) {
			return;
		}
		ServerPlayer player = server.getPlayerList().getPlayer(owner);
		if (player == null) {
			return;
		}
		ItemStack copy = stack.copy();
		CustomData.update(DataComponents.CUSTOM_DATA, copy, t -> t.remove(OWNER));
		// 관전 모드로 보면 부활 대기·불사조 알 동안에도 지워지므로 남은 목숨으로 판정한다
		GameState state = GameState.get(server);
		if (state.battleRoyale() && state.battleRoyaleRun().participant(player.getStringUUID())
				&& state.battleRoyaleRun().livesOf(player.getStringUUID()) <= 0) {
			item.discard();
			return;
		}
		if (!player.isAlive()) {
			List<ItemStack> kept = new ArrayList<>(player.getAttachedOrElse(BoundItems.STASH, List.of()));
			kept.add(copy);
			player.setAttached(BoundItems.STASH, List.copyOf(kept));
			item.discard();
			return;
		}
		if (player.getInventory().add(copy)) {
			item.discard();
		} else {
			item.setItem(copy);
			item.teleportTo(player.getX(), player.getY(), player.getZ());
		}
		Mayhem.LOGGER.debug("sailor trident returned to {}", player.getPlainTextName());
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Flight> it = TRIDENTS.iterator(); it.hasNext();) {
			Flight flight = it.next();
			ThrownTrident trident = flight.trident;
			if (trident.isRemoved()) {
				it.remove();
				continue;
			}
			if (!(trident.getOwner() instanceof ServerPlayer owner) || !trident.isNoPhysics()
					|| owner.level() != trident.level()) {
				flight.last = trident.position();
				continue;
			}
			double speed = ModAttributes.value(owner, ModAttributes.LOYALTY_SPEED);
			Vec3 to = owner.getEyePosition().subtract(trident.position());
			double distance = to.length();
			if (speed > 0 && distance > 1) {
				// 바닐라 충성 귀환(속도 0.05 × 충성 레벨 가속)에 같은 방향 이동을 값만큼 더한다
				Vec3 step = to.normalize().scale(Math.min(distance - 0.5, trident.getDeltaMovement().length() * speed));
				trident.setPos(trident.position().add(step));
				trident.needsSync = true;
			}
			if (ModAttributes.value(owner, ModAttributes.TRIDENT_RETURN) > 0) {
				returnHits(owner, flight);
			}
			flight.last = trident.position();
		}
	}

	/** 항해사 5단계: 돌아오는 길(지난 tick 위치 → 지금 위치)에 닿은 대상마다 1번. 방금 맞힌 대상도 무적 시간과 관계없이 맞는다. */
	private static void returnHits(ServerPlayer owner, Flight flight) {
		ThrownTrident trident = flight.trident;
		ServerLevel level = owner.level();
		Vec3 from = flight.last;
		Vec3 to = trident.position();
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(1),
				e -> !flight.hit.contains(e.getUUID()) && Targets.canHit(owner, e))) {
			AABB box = target.getBoundingBox().inflate(0.3);
			if (!box.contains(from) && !box.contains(to) && box.clip(from, to).isEmpty()) {
				continue;
			}
			flight.hit.add(target.getUUID());
			DamageSource source = trident.damageSources().trident(trident, owner);
			float damage = EnchantmentHelper.modifyDamage(level, trident.getWeaponItem(), target, source, throwDamage(trident, THROW_DAMAGE));
			target.damageCooldownTime = 0;
			if (target.hurtServer(level, source, damage)) {
				level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1F, 1.1F);
			}
		}
	}
}
