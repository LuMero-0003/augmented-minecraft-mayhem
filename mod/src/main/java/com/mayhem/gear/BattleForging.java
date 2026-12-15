package com.mayhem.gear;

import com.mayhem.Mayhem;
import com.mayhem.augment.ModAttributes;
import com.mayhem.combat.Crits;
import com.mayhem.game.GameState;
import com.mayhem.item.ModItems;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 실전 단조(2026-12-16, 속성 {@code mayhem:battle_forging}): 적대 몹·플레이어를 처치하면 그 근접 무기의 내구도가
 * {@link #REPAIR} 회복되고, {@link #KILLS_PER_LEVEL}번 처치할 때마다 단련이 1 올라 공격력 +{@link #ATTACK_PER_LEVEL}
 * (최대 {@link #MAX_LEVEL}단계). 배틀로얄의 플레이어 처치는 {@link #PLAYER_KILLS}번으로 친다.
 * 처치 수는 무기 컴포넌트 {@code mayhem:forged_kills}에 남고, 공격력은 증강을 가진 사람이 들고 있을 때만 붙는다
 * (무기의 속성 컴포넌트를 고치지 않으므로 대장장이 작업대로 네더라이트가 되어도 그대로 이어진다).
 */
public final class BattleForging {
	public static final int REPAIR = 5;
	public static final int KILLS_PER_LEVEL = 8;
	public static final int PLAYER_KILLS = 4;
	public static final int MAX_LEVEL = 6;
	public static final double ATTACK_PER_LEVEL = 0.5;
	private static final int PERIOD = 5;
	private static final Identifier MODIFIER = Mayhem.id("battle_forging");

	private BattleForging() {
	}

	public static void register() {
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			// 소환수·길들인 동물의 처치도 주인 이름으로 다시 오지만 무기로 잡은 것이 아니므로 뺀다
			if (killer instanceof ServerPlayer player && killed != player && source.getEntity() == player
					&& (killed instanceof Enemy || killed instanceof ServerPlayer)) {
				onKill(player, killed, Crits.weaponOf(player, source));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD == 0) {
				server.getPlayerList().getPlayers().forEach(BattleForging::update);
			}
		});
	}

	public static boolean forgeable(ItemStack stack) {
		return stack.is(ItemTags.WEAPON_ENCHANTABLE) || stack.is(ModItems.DAGGERS) || stack.is(Items.TRIDENT);
	}

	/** 단련 단계(0~{@link #MAX_LEVEL}) */
	public static int level(ItemStack stack) {
		return Math.min(MAX_LEVEL, stack.getOrDefault(ModItems.FORGED_KILLS, 0) / KILLS_PER_LEVEL);
	}

	public static void onKill(ServerPlayer player, LivingEntity killed, ItemStack weapon) {
		if (ModAttributes.value(player, ModAttributes.BATTLE_FORGING) <= 0 || !forgeable(weapon)) {
			return;
		}
		if (weapon.isDamaged()) {
			weapon.setDamageValue(Math.max(0, weapon.getDamageValue() - REPAIR));
		}
		int before = level(weapon);
		if (before >= MAX_LEVEL) {
			return;
		}
		boolean duel = killed instanceof ServerPlayer && GameState.get(player.level().getServer()).battleRoyale();
		weapon.set(ModItems.FORGED_KILLS, weapon.getOrDefault(ModItems.FORGED_KILLS, 0) + (duel ? PLAYER_KILLS : 1));
		int after = level(weapon);
		if (after > before) {
			player.sendSystemMessage(Component.translatable("mayhem.battle_forging.up", weapon.getHoverName(), after, MAX_LEVEL), true);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SMITHING_TABLE_USE,
					SoundSource.PLAYERS, 0.8F, 1.1F);
			player.level().sendParticles(ParticleTypes.LAVA, player.getX(), player.getY() + 1, player.getZ(), 8, 0.3, 0.3, 0.3, 0);
			update(player);
		}
	}

	/** 들고 있는 무기의 단련만큼 공격력을 맞춘다. */
	public static void update(ServerPlayer player) {
		ItemStack main = player.getMainHandItem();
		double amount = ModAttributes.value(player, ModAttributes.BATTLE_FORGING) > 0 && forgeable(main)
				? level(main) * ATTACK_PER_LEVEL : 0;
		AttributeInstance attack = player.getAttribute(Attributes.ATTACK_DAMAGE);
		AttributeModifier current = attack.getModifier(MODIFIER);
		if (amount == 0) {
			if (current != null) {
				attack.removeModifier(MODIFIER);
			}
		} else if (current == null || current.amount() != amount) {
			attack.addOrUpdateTransientModifier(new AttributeModifier(MODIFIER, amount, AttributeModifier.Operation.ADD_VALUE));
		}
	}
}
