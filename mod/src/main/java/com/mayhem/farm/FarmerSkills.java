package com.mayhem.farm;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.AugmentService;
import com.mayhem.game.GameState;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 농부 증강.
 * <ul>
 * <li>쑥쑥체조 {@code mayhem:twerk_growth}(확률): 웅크렸다 일어날 때마다 주변({@link #TWERK_RADIUS}칸 × 농부 범위 배율)
 * {@code mayhem:farmer_growable} 블록이 그 확률로 한 단계 자란다(뼛가루와 같은 성장, 뼛가루가 안 되면 무작위 틱).</li>
 * <li>경험의 씨앗 {@code mayhem:harvest_xp}(확률): 다 자란 작물을 캐면 경험치 구슬 1, 그 확률로 증강 경험치(광석 채굴과 같은 양).</li>
 * </ul>
 */
public final class FarmerSkills {
	public static final Holder<Attribute> TWERK = attribute("twerk_growth");
	public static final Holder<Attribute> HARVEST_XP = attribute("harvest_xp");
	public static final int TWERK_RADIUS = 4;
	public static final int TWERK_HEIGHT = 2;

	private static final Set<UUID> SNEAKING = ServerMemory.set();

	private FarmerSkills() {
	}

	private static Holder<Attribute> attribute(String name) {
		return Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE, Mayhem.id(name),
				new RangedAttribute("attribute.name.mayhem." + name, 0.0, 0.0, 1.0));
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FarmerSkills::tick);
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (player instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel) {
				harvest(serverLevel, serverPlayer, pos, state);
			}
		});
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean sneaking = player.isShiftKeyDown();
			boolean was = sneaking ? !SNEAKING.add(player.getUUID()) : SNEAKING.remove(player.getUUID());
			if (!sneaking && was) {
				twerk(player);
			}
		}
	}

	/** 웅크렸다 일어날 때 1번. 자란 블록 수를 돌려준다. */
	public static int twerk(ServerPlayer player) {
		double chance = player.getAttributeValue(TWERK);
		if (chance <= 0 || player.isSpectator()) {
			return 0;
		}
		ServerLevel level = player.level();
		RandomSource random = level.getRandom();
		int[] grown = {0};
		CropGrowth.forEachGrowable(level, player.blockPosition(), CropGrowth.radius(player, TWERK_RADIUS), TWERK_HEIGHT,
				pos -> {
					if (random.nextDouble() >= chance) {
						return;
					}
					BlockState state = level.getBlockState(pos);
					if (state.getBlock() instanceof BonemealableBlock bonemealable
							&& bonemealable.isValidBonemealTarget(level, pos, state, BonemealSource.INTERACTION)) {
						bonemealable.performBonemeal(level, random, pos, state, BonemealSource.INTERACTION);
					} else if (state.isRandomlyTicking()) {
						state.randomTick(level, pos, random);
					} else {
						return;
					}
					grown[0]++;
					level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
							4, 0.3, 0.3, 0.3, 0);
				});
		return grown[0];
	}

	public static boolean mature(BlockState state) {
		if (state.getBlock() instanceof CropBlock crop) {
			return crop.isMaxAge(state);
		}
		if (state.getBlock() instanceof NetherWartBlock) {
			return state.getValue(NetherWartBlock.AGE) >= 3;
		}
		if (state.getBlock() instanceof CocoaBlock) {
			return state.getValue(CocoaBlock.AGE) >= 2;
		}
		return state.is(Blocks.MELON) || state.is(Blocks.PUMPKIN);
	}

	/** 다 자란 작물 수확: 경험치 구슬 1, 확률로 증강 경험치. 증강 경험치를 줬으면 true. */
	public static boolean harvest(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
		double chance = player.getAttributeValue(HARVEST_XP);
		if (chance <= 0 || !mature(state)) {
			return false;
		}
		ExperienceOrb.award(level, Vec3.atCenterOf(pos), 1);
		if (player.getRandom().nextDouble() < chance) {
			AugmentService.earnXp(player, GameState.get(level.getServer()).xpRules().oreMined());
			return true;
		}
		return false;
	}

	public static void init() {
	}
}
