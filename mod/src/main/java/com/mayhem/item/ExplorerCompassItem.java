package com.mayhem.item;

import com.mayhem.Mayhem;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * 탐험가의 나침반: 웅크리고 사용하면 목표 구조물 종류를 바꾸고, 그냥 사용하면 지금 차원에서 가장 가까운 그 구조물을 찾아
 * 바늘이 그쪽을 가리킨다(바닐라 lodestone_tracker, 추적 안 함). 목표 종류는 구조물 태그
 * {@code mayhem:explorer/<이름>}로 정의한다(엔드 도시·요새 제외). 검색은 서버에서만.
 */
public class ExplorerCompassItem extends Item {
	public static final List<String> TARGETS = List.of("village", "shipwreck", "pyramid", "ruined_portal",
			"trial_chambers", "ancient_city", "trail_ruins", "ocean_ruin", "monument", "mansion", "pillager_outpost",
			"abandoned_camp", "igloo", "swamp_hut", "fortress", "bastion_remnant");
	/** /locate와 같은 검색 반경(청크) */
	public static final int SEARCH_CHUNKS = 100;
	public static final int COOLDOWN_TICKS = 40;

	public ExplorerCompassItem(Properties properties) {
		super(properties);
	}

	public static TagKey<Structure> tag(int index) {
		return TagKey.create(Registries.STRUCTURE, Mayhem.id("explorer/" + TARGETS.get(index)));
	}

	public static Component targetName(int index) {
		return Component.translatable("mayhem.explorer.target." + TARGETS.get(index));
	}

	public static int target(ItemStack stack) {
		return Math.floorMod(stack.getOrDefault(ModItems.EXPLORER_TARGET, 0), TARGETS.size());
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
			return InteractionResult.SUCCESS;
		}
		ItemStack stack = player.getItemInHand(hand);
		if (player.isSecondaryUseActive()) {
			select(stack, (target(stack) + 1) % TARGETS.size());
			serverPlayer.sendSystemMessage(Component.translatable("mayhem.explorer.selected", targetName(target(stack))), true);
			level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.4F, 1.4F);
			return InteractionResult.SUCCESS;
		}
		locate(serverLevel, serverPlayer, stack);
		player.getCooldowns().addCooldown(stack, COOLDOWN_TICKS);
		return InteractionResult.SUCCESS;
	}

	/** 목표 종류를 바꾸고 이전 위치는 지운다. 설명줄에 현재 목표를 적는다. */
	public static void select(ItemStack stack, int index) {
		stack.set(ModItems.EXPLORER_TARGET, index);
		stack.remove(DataComponents.LODESTONE_TRACKER);
		stack.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("mayhem.explorer.lore",
				targetName(index)).withStyle(ChatFormatting.GRAY))));
	}

	/** 가장 가까운 목표를 찾아 바늘을 맞춘다. @return 찾은 위치(없으면 null) */
	public static BlockPos locate(ServerLevel level, ServerPlayer player, ItemStack stack) {
		int index = target(stack);
		long started = System.nanoTime();
		BlockPos found = level.findNearestMapStructure(tag(index), player.blockPosition(), SEARCH_CHUNKS, false);
		Mayhem.LOGGER.debug("Explorer compass {} search took {} ms", TARGETS.get(index),
				(System.nanoTime() - started) / 1_000_000);
		if (found == null) {
			stack.remove(DataComponents.LODESTONE_TRACKER);
			player.sendSystemMessage(Component.translatable("mayhem.explorer.not_found", targetName(index)), true);
			return null;
		}
		stack.set(DataComponents.LODESTONE_TRACKER,
				new LodestoneTracker(Optional.of(GlobalPos.of(level.dimension(), found)), false));
		int distance = (int) Math.sqrt(found.distSqr(new BlockPos(player.getBlockX(), found.getY(), player.getBlockZ())));
		player.sendSystemMessage(Component.translatable("mayhem.explorer.found", targetName(index), distance), true);
		level.playSound(null, player.blockPosition(), SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 0.6F, 1.0F);
		return found;
	}
}
