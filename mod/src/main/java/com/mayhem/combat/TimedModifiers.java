package com.mayhem.combat;

import com.mayhem.ServerMemory;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/** 정해진 시간 동안만 붙는 transient 속성 모디파이어(덫의 속박, 전쟁의 북 공격력 등). 같은 id는 시간을 갱신한다. 저장하지 않는다. */
public final class TimedModifiers {
	private record Entry(LivingEntity entity, Holder<Attribute> attribute, Identifier id, int endTick) {
	}

	private static final List<Entry> ENTRIES = ServerMemory.list();

	private TimedModifiers() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TimedModifiers::tick);
	}

	public static void apply(LivingEntity entity, Holder<Attribute> attribute, Identifier id, double amount,
			AttributeModifier.Operation operation, int ticks) {
		AttributeInstance instance = entity.getAttribute(attribute);
		if (instance == null || entity.level().getServer() == null) {
			return;
		}
		instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
		int end = entity.level().getServer().getTickCount() + ticks;
		ENTRIES.removeIf(e -> e.entity() == entity && e.id().equals(id) && e.attribute().equals(attribute));
		ENTRIES.add(new Entry(entity, attribute, id, end));
	}

	private static void tick(MinecraftServer server) {
		if (ENTRIES.isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		ENTRIES.removeIf(e -> {
			if (now < e.endTick() && e.entity().isAlive() && !e.entity().isRemoved()) {
				return false;
			}
			AttributeInstance instance = e.entity().getAttribute(e.attribute());
			if (instance != null) {
				instance.removeModifier(e.id());
			}
			return true;
		});
	}

	public static void init() {
	}
}