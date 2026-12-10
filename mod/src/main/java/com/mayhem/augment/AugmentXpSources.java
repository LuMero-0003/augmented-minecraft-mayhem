package com.mayhem.augment;

import com.mayhem.game.GameState;
import net.minecraft.network.chat.Component;
import com.mayhem.game.GamePhase;
import com.mayhem.monster.MonsterAugments;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;

/**
 * 증강 경험치 획득 경로: 적대 몹 처치(강화 몹은 강화 수만큼 보너스), 광석 채굴(c:ores), 발전과제 달성(표시되는 것만),
 * 전리품 상자 첫 열기.
 * 발전과제는 Fabric 이벤트가 없어 PlayerAdvancementsMixin이 onAdvancementDone을 호출한다.
 */
public final class AugmentXpSources {
	/** 전리품 상자 경험치 배율 보너스(+0.5 = +50%). */
	public static final net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> CHEST_XP_BONUS =
			net.minecraft.core.Registry.registerForHolder(net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE,
					com.mayhem.Mayhem.id("chest_xp_bonus"), new net.minecraft.world.entity.ai.attributes.RangedAttribute(
							"attribute.name.mayhem.chest_xp_bonus", 0.0, 0.0, 10.0));

	private AugmentXpSources() {
	}

	/**
	 * 플레이어가 전리품 상자(루트 테이블이 남은 컨테이너)를 처음 열었을 때(mixin/LootTableFillMixin).
	 * 경험치 = xp_rules.chest_opened × (1 + mayhem:chest_xp_bonus). 큰 상자는 반쪽마다 따로 센다.
	 */
	public static void onLootContainerOpened(ServerPlayer player) {
		int base = GameState.get(player.level().getServer()).xpRules().chestOpened();
		double bonus = player.getAttributes().hasAttribute(CHEST_XP_BONUS) ? player.getAttributeValue(CHEST_XP_BONUS) : 0;
		int amount = (int) Math.round(base * (1 + bonus));
		if (amount > 0) {
			AugmentService.addXp(player, amount);
		}
	}

	public static void register() {
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			if (killer instanceof ServerPlayer player && killed instanceof Enemy) {
				GameState state = GameState.get(level.getServer());
				// 강화 몹은 강화 수만큼 추가 경험치
				int augments = killed instanceof Mob mob ? MonsterAugments.applied(mob).size() : 0;
				AugmentService.addXp(player, state.xpRules().hostileKill() + augments * state.monsterRules().xpPerAugment());
				// 강화 몹은 강화 수가 많을수록 높은 확률로 증강 조각 1개
				if (state.phase() == GamePhase.RUNNING
						&& player.getRandom().nextDouble() < state.monsterRules().fragmentChance(augments)) {
					AugmentService.addFragments(player, 1);
					player.sendSystemMessage(Component.translatable("mayhem.monster.fragment_drop"), true);
				}
			}
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (player instanceof ServerPlayer serverPlayer && state.is(ConventionalBlockTags.ORES)) {
				AugmentService.addXp(serverPlayer, GameState.get(serverPlayer.level().getServer()).xpRules().oreMined());
			}
		});
	}

	public static void onAdvancementDone(ServerPlayer player, AdvancementHolder advancement) {
		// 레시피 해금 등 화면에 표시되지 않는 발전과제는 제외한다.
		if (advancement.value().display().isPresent()) {
			AugmentService.addXp(player, GameState.get(player.level().getServer()).xpRules().advancement());
		}
	}
}
