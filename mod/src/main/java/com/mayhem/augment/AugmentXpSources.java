package com.mayhem.augment;

import com.mayhem.game.GameState;
import net.minecraft.network.chat.Component;
import com.mayhem.monster.MonsterAugments;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;

/**
 * 증강 경험치 획득 경로: 몹 처치(MobXp: 최대 체력 비례, 평화·중립은 자연 스폰만, 강화 몹은 강화 수만큼 보너스),
 * 광석 채굴(OreXp: 광석별 값, 플레이어가 놓은 광석 제외), 발전과제 달성(표시되는 것만, 도전은 더 많이),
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
		onLootContainerOpened(player, null);
	}

	/** table: 루트 테이블의 random_sequence(바닐라는 테이블 id). 해적 깃발 shipwreck_xp: 난파선·묻힌 보물 상자면 경험치 ×(1 + 값) */
	public static void onLootContainerOpened(ServerPlayer player, net.minecraft.resources.@org.jspecify.annotations.Nullable Identifier table) {
		int base = GameState.get(player.level().getServer()).xpRules().chestOpened();
		double bonus = player.getAttributes().hasAttribute(CHEST_XP_BONUS) ? player.getAttributeValue(CHEST_XP_BONUS) : 0;
		if (table != null && (table.getPath().startsWith("chests/shipwreck") || table.getPath().equals("chests/buried_treasure"))) {
			base = (int) Math.round(base * (1 + ModAttributes.value(player, ModAttributes.SHIPWRECK_XP)));
		}
		int amount = (int) Math.round(base * (1 + bonus) * com.mayhem.game.StartEffects.treasureScale(player.level().getServer()));
		if (amount <= 0 || !GameState.get(player.level().getServer()).isPlaying()) {
			return;
		}
		AugmentService.earnXp(player, amount);
		// 첫 발견 알림(2026-12-13): 효과음 + 채팅, 표시 값은 관리자 배율을 곱한 실제 지급량
		int shown = (int) Math.round(amount * GameState.get(player.level().getServer()).xpRules().multiplierPercent() / 100.0);
		player.sendSystemMessage(Component.translatable("mayhem.augment.treasure_found", shown)
				.withStyle(net.minecraft.ChatFormatting.GOLD));
		player.level().playSound(null, player.blockPosition(), com.mayhem.skill.ModSounds.EVENT_TREASURE,
				net.minecraft.sounds.SoundSource.PLAYERS, 0.8F, 1F);
	}

	public static void register() {
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			if (killer instanceof ServerPlayer player && killed instanceof Mob mob && !(killed instanceof com.mayhem.combat.PhoenixEgg)) {
				GameState state = GameState.get(level.getServer());
				// 처치 난이도(최대 체력) 비례 + 강화 몹은 강화 수만큼 추가 경험치
				int augments = MonsterAugments.applied(mob).size();
				int xp = MobXp.xp(level.getServer(), mob) + augments * state.monsterRules().xpPerAugment();
				// 박제사: 보스 처치 증강 경험치 2배
				// 사냥꾼 3 mob_xp_bonus: 몹 처치 경험치 +배율
			double bonus = (1 + ModAttributes.value(player, ModAttributes.MOB_XP_BONUS))
					* com.mayhem.game.StartEffects.monsterScale(player.level().getServer());
			AugmentService.earnXp(player, (int) Math.round(com.mayhem.combat.Hunter.bossMultiplier(player, mob) * xp * bonus));
				if (!(killed instanceof Enemy)) {
					return;
				}
				// 강화 몹은 강화 수가 많을수록 높은 확률로 증강 조각 1개
				if (state.isPlaying()
						&& player.getRandom().nextDouble() < Math.min(1, state.monsterRules().fragmentChance(augments)
								* (1 + ModAttributes.value(player, ModAttributes.ELITE_FRAGMENT)))) {
					AugmentService.addFragments(player, 1);
					player.sendSystemMessage(Component.translatable("mayhem.monster.fragment_drop"), true);
				}
			}
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			// 플레이어가 놓은 광석은 경험치 없음(섬세한 손길·고대 잔해 복사 방지)
			if (player instanceof ServerPlayer serverPlayer && state.is(ConventionalBlockTags.ORES)
					&& !com.mayhem.mining.PlacedOres.consume(serverPlayer.level(), pos)) {
				AugmentService.earnXp(serverPlayer, OreXp.xp(serverPlayer.level().getServer(), state));
			}
		});
	}

	public static void onAdvancementDone(ServerPlayer player, AdvancementHolder advancement) {
		// 레시피 해금 등 화면에 표시되지 않는 발전과제와 모드 탭의 뿌리(시작하면 바로 달성)는 제외한다.
		var display = advancement.value().display();
		if (display.isEmpty() || advancement.id().equals(ModAdvancements.ROOT)) {
			return;
		}
		XpRules rules = GameState.get(player.level().getServer()).xpRules();
		// 도전(보라색) 발전과제는 더 많이
		AugmentService.earnXp(player, display.get().type() == net.minecraft.advancements.AdvancementType.CHALLENGE
				? rules.advancementChallenge() : rules.advancement());
	}
}
