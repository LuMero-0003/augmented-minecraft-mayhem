package com.mayhem.wild;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.ModAttributes;
import com.mayhem.game.GameState;
import com.mayhem.item.BoundItems;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;

/**
 * 항해사 시너지(2026-12-14). 보트 속도는 mixin/BoatDriverMixin, 삼지창 피해는 combat/NewDamageMods, 난파선 경험치는 AugmentXpSources.
 * <ul>
 * <li>항해사의 삼지창(항해사 3, 사용자 지정 데이터 {@code mayhem_sailor}): 던지면 주인 UUID를 아이템에 적고, 아이템 엔티티가 되면
 * 바로 주인에게 간다(살아 있으면 인벤토리, 죽어 있으면 귀속 보관함 = 부활 뒤 지급, 배틀로얄에서 탈락했으면 사라짐).</li>
 * <li>{@code loyalty_speed}(항해사 4·삼지창 달인): 충성 삼지창이 돌아오는 속도 ×(1 + 값).</li>
 * </ul>
 */
public final class Sailor {
	public static final String MARK = "mayhem_sailor";
	public static final String OWNER = "mayhem_owner";

	private static final List<ThrownTrident> TRIDENTS = ServerMemory.list();

	private Sailor() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof ThrownTrident trident && trident.getOwner() instanceof ServerPlayer owner) {
				ItemStack stack = trident.getPickupItemStackOrigin();
				if (isSailorTrident(stack)) {
					CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(OWNER, owner.getUUID().toString()));
				}
				TRIDENTS.add(trident);
			} else if (entity instanceof ItemEntity item && isSailorTrident(item.getItem())) {
				deliver(level.getServer(), item);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Sailor::tick);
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
		if (GameState.get(server).battleRoyale() && player.isSpectator()) {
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
		for (Iterator<ThrownTrident> it = TRIDENTS.iterator(); it.hasNext();) {
			ThrownTrident trident = it.next();
			if (trident.isRemoved()) {
				it.remove();
				continue;
			}
			if (!(trident.getOwner() instanceof ServerPlayer owner) || !trident.isNoPhysics()) {
				continue;
			}
			double speed = ModAttributes.value(owner, ModAttributes.LOYALTY_SPEED);
			if (speed <= 0 || owner.level() != trident.level()) {
				continue;
			}
			Vec3 to = owner.getEyePosition().subtract(trident.position());
			double distance = to.length();
			if (distance > 1) {
				// 바닐라 충성 귀환(속도 0.05 × 충성 레벨 가속)에 같은 방향 이동을 값만큼 더한다
				Vec3 step = to.normalize().scale(Math.min(distance - 0.5, trident.getDeltaMovement().length() * speed));
				trident.setPos(trident.position().add(step));
				trident.needsSync = true;
			}
		}
	}
}
