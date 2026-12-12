package com.mayhem.augment;

import com.mayhem.Mayhem;
import com.mayhem.game.GameState;
import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A4: 네더라이트 등급 선택권 획득.
 * <ul>
 * <li>보스(태그 {@code mayhem:netherite_bosses}: 엔더드래곤·위더·워든) 처치: 근처({@link #BOSS_RADIUS}칸) 플레이어마다 보스 종류별로
 * 게임당 최초 1회만 지급한다(보스만으로 최대 3회).</li>
 * <li>네더라이트 주괴 사용(우클릭): 첫 번째는 1개, 그다음부터 2배씩(1, 2, 4, 8…) 소모하고 1개 지급.</li>
 * </ul>
 * 진행 중(RUNNING)에만 동작한다.
 */
public final class NetheriteRewards {
	public static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE, Mayhem.id("netherite_bosses"));
	/** 보스가 죽은 위치에서 이 거리 안의 플레이어가 보상을 받는다(같은 차원). */
	public static final double BOSS_RADIUS = 128;
	/** 비용이 int를 넘지 않도록 사용 횟수 상한(2^30개는 사실상 불가능). */
	private static final int MAX_INGOT_USES = 30;

	private NetheriteRewards() {
	}

	public static void register() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> onDeath(entity));
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (!(player instanceof ServerPlayer serverPlayer) || !player.getItemInHand(hand).is(Items.NETHERITE_INGOT)) {
				return InteractionResult.PASS;
			}
			return useIngot(serverPlayer);
		});
	}

	/** 다음 주괴 사용 비용. */
	public static int ingotCost(PlayerAugmentData data) {
		return 1 << Math.min(data.ingotUses(), MAX_INGOT_USES);
	}

	public static void onDeath(LivingEntity entity) {
		if (!entity.getType().builtInRegistryHolder().is(BOSSES) || !(entity.level() instanceof ServerLevel level)
				|| !GameState.get(level.getServer()).isPlaying()) {
			return;
		}
		Identifier boss = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
		List<ServerPlayer> nearby = level.getPlayers(p -> !p.isSpectator() && p.isAlive()
				&& p.distanceToSqr(entity) <= BOSS_RADIUS * BOSS_RADIUS);
		for (ServerPlayer player : nearby) {
			rewardBoss(player, boss, entity.getDisplayName());
		}
	}

	/** @return 보상을 줬으면 true(이미 받은 보스면 false) */
	public static boolean rewardBoss(ServerPlayer player, Identifier boss, Component bossName) {
		if (AugmentService.data(player).bossRewards().contains(boss)) {
			return false;
		}
		// 박제사: 보스 보상 2배(네더라이트 선택권 포함)
		int tokens = ModAttributes.value(player, ModAttributes.TAXIDERMIST) > 0 ? 2 : 1;
		AugmentService.update(player, data -> data.withBossReward(boss)
				.withNetheriteTokens(data.netheriteTokens() + tokens));
		player.sendSystemMessage(Component.translatable("mayhem.netherite.boss", bossName));
		celebrate(player);
		Mayhem.LOGGER.info("{} earned a netherite token for defeating {}", player.getPlainTextName(), boss);
		return true;
	}

	public static InteractionResult useIngot(ServerPlayer player) {
		if (!GameState.get(player.level().getServer()).isPlaying() || player.isSpectator()) {
			return InteractionResult.PASS;
		}
		PlayerAugmentData data = AugmentService.data(player);
		int cost = ingotCost(data);
		SimpleContainer none = new SimpleContainer(0);
		int owned = player.getInventory().clearOrCountMatchingItems(NetheriteRewards::isIngot, true, Integer.MAX_VALUE, none);
		if (owned < cost) {
			player.sendSystemMessage(Component.translatable("mayhem.netherite.ingot_needed", cost, owned), true);
			return InteractionResult.FAIL;
		}
		player.getInventory().clearOrCountMatchingItems(NetheriteRewards::isIngot, false, cost, none);
		player.inventoryMenu.broadcastChanges();
		AugmentService.update(player, d -> d.withIngotUses(Math.min(d.ingotUses() + 1, MAX_INGOT_USES))
				.withNetheriteTokens(d.netheriteTokens() + 1));
		player.sendSystemMessage(Component.translatable("mayhem.netherite.ingot_used", cost,
				ingotCost(AugmentService.data(player))));
		celebrate(player);
		Mayhem.LOGGER.info("{} traded {} netherite ingots for a netherite token", player.getPlainTextName(), cost);
		return InteractionResult.SUCCESS;
	}

	private static boolean isIngot(ItemStack stack) {
		return stack.is(Items.NETHERITE_INGOT);
	}

	private static void celebrate(ServerPlayer player) {
		player.level().playSound(null, player.blockPosition(), SoundEvents.SMITHING_TABLE_USE, SoundSource.PLAYERS, 1F, 0.8F);
		if (player.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, player.getX(), player.getY() + 1, player.getZ(), 20,
					0.4, 0.6, 0.4, 0.02);
		}
	}
}
