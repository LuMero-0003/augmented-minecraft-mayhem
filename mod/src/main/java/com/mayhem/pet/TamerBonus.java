package com.mayhem.pet;

import com.mayhem.Mayhem;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Player;

/**
 * 조련사 시너지: 주인 속성 {@code mayhem:pet_health}(최대 체력 배율 +)·{@code mayhem:pet_damage}(공격력 배율 +)를
 * 주인이 접속 중일 때 그 플레이어의 길들인 동물(늑대·고양이·앵무새·말 등 바닐라 소유 개체)과 소환수에 transient 모디파이어로 건다.
 * {@link #PERIOD} tick마다 플레이어 {@link #RANGE}칸 안의 개체만 다시 계산한다.
 */
public final class TamerBonus {
	public static final int PERIOD = 20;
	public static final double RANGE = 64;
	public static final Holder<Attribute> HEALTH = attribute("pet_health");
	public static final Holder<Attribute> DAMAGE = attribute("pet_damage");
	private static final Identifier MODIFIER = Mayhem.id("tamer");

	private TamerBonus() {
	}

	private static Holder<Attribute> attribute(String name) {
		return Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE, Mayhem.id(name),
				new RangedAttribute("attribute.name.mayhem." + name, 0.0, 0.0, 5.0));
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD == 0) {
				update(server);
			}
		});
	}

	static void update(MinecraftServer server) {
		Set<UUID> done = new HashSet<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			for (LivingEntity entity : player.level().getEntitiesOfClass(LivingEntity.class,
					player.getBoundingBox().inflate(RANGE), e -> !(e instanceof Player))) {
				if (done.add(entity.getUUID())) {
					apply(server, entity);
				}
			}
		}
	}

	public static UUID owner(LivingEntity entity) {
		Companion companion = Companion.of(entity);
		if (companion != null) {
			return companion.kind().equals("admin") ? null : companion.owner();
		}
		if (entity instanceof OwnableEntity ownable && ownable.getOwnerReference() != null) {
			return ownable.getOwnerReference().getUUID();
		}
		return null;
	}

	public static void apply(MinecraftServer server, LivingEntity entity) {
		UUID ownerId = owner(entity);
		ServerPlayer owner = ownerId == null ? null : server.getPlayerList().getPlayer(ownerId);
		set(entity, Attributes.MAX_HEALTH, owner == null ? 0 : owner.getAttributeValue(HEALTH));
		set(entity, Attributes.ATTACK_DAMAGE, owner == null ? 0 : owner.getAttributeValue(DAMAGE));
	}

	private static void set(LivingEntity entity, Holder<Attribute> attribute, double amount) {
		AttributeInstance instance = entity.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		AttributeModifier current = instance.getModifier(MODIFIER);
		if (amount <= 0) {
			if (current != null) {
				instance.removeModifier(MODIFIER);
			}
			return;
		}
		if (current == null || current.amount() != amount) {
			instance.addOrUpdateTransientModifier(
					new AttributeModifier(MODIFIER, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}
}
