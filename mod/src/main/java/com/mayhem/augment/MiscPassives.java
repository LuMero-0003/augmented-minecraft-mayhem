package com.mayhem.augment;

import com.mayhem.Mayhem;
import com.mayhem.game.GameState;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 시너지 없는 증강·작은 패시브 모음(2026-12-13).
 * <ul>
 * <li>보험(게임 표식 {@code insurance}): 다음 사망 1번 인벤토리 전체 유지 / 차원 주머니 {@code mayhem:keep_hotbar}: 사망 시 단축바 유지.
 * 사망 직전(PlayerDeathBoundMixin) 같은 칸 번호로 첨부 {@code mayhem:kept_slots}에 빼 두고 부활·접속 시 그 칸에 돌려준다.</li>
 * <li>되감기 사망(표식 {@code rewind_death}): 사망 1번, 죽은 자리에서 부활</li>
 * <li>대기만성 {@code mayhem:late_bloomer}(레벨당 최대 체력): 얻은 뒤 오른 증강 레벨 × 값, 최대 {@link #LATE_BLOOMER_MAX}</li>
 * <li>캠핑의 달인 {@code mayhem:camp_spawn}: 빈손으로 불 붙은 모닥불 우클릭 = 스폰 지점</li>
 * <li>식목일 {@code mayhem:arbor_day}: 땅 위 원목을 캐면 맞는 묘목을 심고, 원목에서 확률(값)로 사과</li>
 * <li>이자 {@code mayhem:fragment_interest}: 진행 5분마다 보유 조각 10개당 값만큼 조각</li>
 * <li>풍년 {@code mayhem:harvest_double}(확률): 다 자란 작물 수확물 한 번 더</li>
 * </ul>
 */
public final class MiscPassives {
	public static final double LATE_BLOOMER_MAX = 10;
	public static final int INTEREST_TICKS = 6000;
	private static final Identifier LATE_BLOOMER_ID = Mayhem.id("late_bloomer");

	private record Kept(int slot, ItemStack stack) {
		static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("slot").forGetter(Kept::slot),
				ItemStack.CODEC.fieldOf("stack").forGetter(Kept::stack)).apply(i, Kept::new));
	}

	public static final AttachmentType<List<Kept>> KEPT = AttachmentRegistry.<List<Kept>>builder()
			.persistent(Kept.CODEC.listOf()).copyOnDeath().initializer(List::of).buildAndRegister(Mayhem.id("kept_slots"));
	/** 되감기 사망: 부활할 자리 */
	public static final AttachmentType<GlobalPos> REWIND_POS = AttachmentRegistry.<GlobalPos>builder()
			.persistent(GlobalPos.CODEC).copyOnDeath().buildAndRegister(Mayhem.id("rewind_death_pos"));

	private MiscPassives() {
	}

	public static void register() {
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			restore(newPlayer);
			rewindRespawn(newPlayer);
		});
		ServerPlayerEvents.JOIN.register(MiscPassives::restore);
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				onDeath(player);
			}
		});
		// 독 바른 칼날 {@code mayhem:backstab_poison}(초): 뒤치기 근접이면 독 II
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0 && source.is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK)
					&& source.getEntity() instanceof ServerPlayer attacker && entity.isAlive()) {
				double seconds = ModAttributes.value(attacker, ModAttributes.BACKSTAB_POISON);
				if (seconds > 0 && com.mayhem.stealth.Assassin.behind(attacker, entity)) {
					entity.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON,
							(int) Math.round(seconds * 20), 1), attacker);
					attacker.level().sendParticles(net.minecraft.core.particles.ColorParticleOption.create(
							net.minecraft.core.particles.ParticleTypes.ENTITY_EFFECT, 0xFF4E9331), entity.getX(),
							entity.getY() + entity.getBbHeight() * 0.6, entity.getZ(), 14, 0.25, 0.3, 0.25, 1);
					attacker.level().sendParticles(net.minecraft.core.particles.ParticleTypes.ITEM_SLIME, entity.getX(),
							entity.getY() + entity.getBbHeight() * 0.6, entity.getZ(), 6, 0.2, 0.2, 0.2, 0.05);
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(MiscPassives::tick);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!(player instanceof ServerPlayer serverPlayer) || hand != InteractionHand.MAIN_HAND
					|| !player.getMainHandItem().isEmpty() || ModAttributes.value(player, ModAttributes.CAMP_SPAWN) <= 0) {
				return InteractionResult.PASS;
			}
			BlockState state = level.getBlockState(hit.getBlockPos());
			if (!(state.getBlock() instanceof CampfireBlock) || !CampfireBlock.isLitCampfire(state)) {
				return InteractionResult.PASS;
			}
			BlockPos pos = hit.getBlockPos();
			serverPlayer.setRespawnPosition(new ServerPlayer.RespawnConfig(
					net.minecraft.world.level.storage.LevelData.RespawnData.of(level.dimension(), pos.above(), player.getYRot(), 0),
					true), false);
			serverPlayer.sendSystemMessage(Component.translatable("mayhem.camp.spawn_set"), true);
			level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.6F, 1.4F);
			return InteractionResult.SUCCESS;
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (!(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel serverLevel)
					|| !GameState.get(serverLevel.getServer()).isPlaying()) {
				return;
			}
			arborDay(serverLevel, serverPlayer, pos, state);
			bumperHarvest(serverLevel, serverPlayer, pos, state);
		});
	}

	// ---- 사망 시 유지 ----

	/** PlayerDeathBoundMixin: 장비를 떨어뜨리기 전 */
	public static void stashOnDeath(ServerPlayer player) {
		// 사망 보험 II {@code mayhem:keep_inventory}: 횟수 제한 없이 전부 유지(사망 보험 I 횟수는 쓰지 않는다)
		// 배틀로얄 참가자도 항상 유지(2026-12-14)
		boolean always = ModAttributes.value(player, ModAttributes.KEEP_INVENTORY) > 0
				|| com.mayhem.game.BrRespawn.keepsInventory(player);
		boolean insured = always || AugmentMarks.get(player, "insurance", 0) > 0;
		boolean hotbar = ModAttributes.value(player, ModAttributes.KEEP_HOTBAR) > 0;
		if (!insured && !hotbar) {
			return;
		}
		if (insured && !always) {
			AugmentMarks.add(player, "insurance", -1);
			player.sendSystemMessage(Component.translatable("mayhem.insurance.used"));
		}
		Inventory inventory = player.getInventory();
		List<Kept> kept = new ArrayList<>(player.getAttachedOrElse(KEPT, List.of()));
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (!stack.isEmpty() && (insured || i < Inventory.getSelectionSize())) {
				kept.add(new Kept(i, stack.copy()));
				inventory.setItem(i, ItemStack.EMPTY);
			}
		}
		player.setAttached(KEPT, List.copyOf(kept));
	}

	private static void restore(ServerPlayer player) {
		List<Kept> kept = player.getAttachedOrElse(KEPT, List.of());
		if (kept.isEmpty() || !player.isAlive()) {
			return;
		}
		player.setAttached(KEPT, List.of());
		Inventory inventory = player.getInventory();
		for (Kept entry : kept) {
			if (entry.slot() < inventory.getContainerSize() && inventory.getItem(entry.slot()).isEmpty()) {
				inventory.setItem(entry.slot(), entry.stack());
			} else {
				ItemGrants.give(player, entry.stack());
			}
		}
	}

	/** 새 게임 초기화(PlayerReset) */
	public static void clear(ServerPlayer player) {
		player.setAttached(KEPT, List.of());
		player.removeAttached(REWIND_POS);
	}

	/** 사망 시(ALLOW_DEATH 뒤): 되감기 사망 횟수가 있으면 자리를 기억한다 */
	public static void onDeath(ServerPlayer player) {
		if (AugmentMarks.get(player, "rewind_death", 0) > 0) {
			AugmentMarks.add(player, "rewind_death", -1);
			player.setAttached(REWIND_POS, GlobalPos.of(player.level().dimension(), player.blockPosition()));
		}
	}

	private static void rewindRespawn(ServerPlayer player) {
		GlobalPos pos = player.getAttached(REWIND_POS);
		if (pos == null) {
			return;
		}
		player.removeAttached(REWIND_POS);
		ServerLevel level = player.level().getServer().getLevel(pos.dimension());
		if (level == null) {
			return;
		}
		BlockPos at = pos.pos();
		if (at.getY() < level.getMinY()) {
			at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
		}
		player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), player.getYRot(), player.getXRot(),
				true);
		player.sendSystemMessage(Component.translatable("mayhem.rewind_death.used"));
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1, player.getZ(), 40, 0.4, 0.8, 0.4, 0.05);
	}

	// ---- 주기 ----

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		GameState state = GameState.get(server);
		boolean interest = state.isPlaying() && state.elapsedTicks() > 0 && state.elapsedTicks() / INTEREST_TICKS
				!= (state.elapsedTicks() - 20) / INTEREST_TICKS;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			lateBloomer(player);
			double rate = ModAttributes.value(player, ModAttributes.FRAGMENT_INTEREST);
			if (interest && rate > 0) {
				int gain = (int) Math.floor(AugmentService.data(player).fragments() / 10 * rate);
				if (gain > 0) {
					AugmentService.addFragments(player, gain);
					player.sendSystemMessage(Component.translatable("mayhem.interest.paid", gain), true);
				}
			}
		}
	}

	private static void lateBloomer(ServerPlayer player) {
		AttributeInstance health = player.getAttribute(Attributes.MAX_HEALTH);
		if (health == null) {
			return;
		}
		double per = ModAttributes.value(player, ModAttributes.LATE_BLOOMER);
		if (per <= 0) {
			if (health.getModifier(LATE_BLOOMER_ID) != null) {
				health.removeModifier(LATE_BLOOMER_ID);
			}
			return;
		}
		int start = AugmentMarks.get(player, "late_bloomer_start", AugmentService.data(player).level());
		double bonus = Math.min(LATE_BLOOMER_MAX, Math.max(0, AugmentService.data(player).level() - start) * per);
		AttributeModifier current = health.getModifier(LATE_BLOOMER_ID);
		if (current == null || current.amount() != bonus) {
			health.addOrUpdateTransientModifier(new AttributeModifier(LATE_BLOOMER_ID, bonus, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	// ---- 채집 ----

	private static void arborDay(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
		double appleChance = ModAttributes.value(player, ModAttributes.ARBOR_DAY);
		if (appleChance <= 0 || !state.is(BlockTags.LOGS)) {
			return;
		}
		if (player.getRandom().nextDouble() < appleChance) {
			Block.popResource(level, pos, new ItemStack(Items.APPLE));
		}
		if (!level.getBlockState(pos).isAir() || !level.getBlockState(pos.below()).is(BlockTags.DIRT)) {
			return;
		}
		Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		String path = id.getPath().replace("stripped_", "");
		String sapling = path.equals("mangrove_log") ? "mangrove_propagule"
				: path.endsWith("_log") ? path.substring(0, path.length() - 4) + "_sapling" : null;
		if (sapling == null) {
			return;
		}
		Optional<Block> block = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath(id.getNamespace(), sapling));
		block.map(Block::defaultBlockState).filter(s -> s.canSurvive(level, pos)).ifPresent(s -> {
			level.setBlockAndUpdate(pos, s);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0);
		});
	}

	private static void bumperHarvest(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
		double chance = ModAttributes.value(player, ModAttributes.HARVEST_DOUBLE);
		if (chance <= 0 || !(state.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(state)
				|| player.getRandom().nextDouble() >= chance) {
			return;
		}
		for (ItemStack drop : Block.getDrops(state, level, pos, null, player, player.getMainHandItem())) {
			Block.popResource(level, pos, drop);
		}
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0);
	}

	/** 허수아비 {@code mayhem:scarecrow}(반경): 그 안의 농지는 밟아도 망가지지 않고 토끼가 작물을 먹지 않는다 */
	public static boolean guarded(ServerLevel level, BlockPos pos) {
		Vec3 center = Vec3.atCenterOf(pos);
		for (ServerPlayer player : level.players()) {
			double radius = ModAttributes.value(player, ModAttributes.SCARECROW);
			if (radius > 0 && player.position().distanceToSqr(center) <= radius * radius) {
				return true;
			}
		}
		return false;
	}

	public static void init() {
	}
}