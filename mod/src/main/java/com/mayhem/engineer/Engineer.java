package com.mayhem.engineer;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.ModAttributes;
import com.mayhem.item.ModItems;
import com.mayhem.skill.FallGuard;
import com.mayhem.skill.ModSounds;
import com.mayhem.skill.Skill;
import com.mayhem.skill.Skills;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 기술자(2026-12-13).
 * <ul>
 * <li>{@code mayhem:own_explosion_immune}(기술자 2): 내가 일으킨 폭발(TNT·지뢰 등) 피해 면역 — DamageHooks.immune</li>
 * <li>{@code mayhem:device_damage}(기술자 3): 장치(포탑 화살·지뢰 폭발) 피해 × (1 + 값)</li>
 * <li>{@code mayhem:device_slots}(기술자 4): 동시에 둘 수 있는 장치 + 값(포탑 기본 {@link #TURRET_BASE}, 지뢰 기본 {@link #MINE_BASE}).
 * 넘치면 가장 오래된 것이 사라진다.</li>
 * <li>{@code mayhem:trap_recipe}·{@code mayhem:landmine_recipe}: 이 속성이 있어야 덫·지뢰를 제작할 수 있다(mixin/CraftingMenuRecipeMixin),
 * 1초마다 레시피를 레시피 책에 넣는다.</li>
 * </ul>
 * 스킬: turret(휴대용 포탑), tnt_toss(불붙은 TNT 던지기). 아이템: 갈고리 총(GrapplingHookItem).
 */
public final class Engineer {
	public static final int TURRET_BASE = 1;
	public static final int MINE_BASE = 3;
	public static final float MINE_POWER = 3F;
	public static final int TNT_FUSE = 40;

	private static Block registerBlock(String path, java.util.function.Function<BlockBehaviour.Properties, Block> factory,
			BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Mayhem.id(path));
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, Mayhem.id(path));
		Registry.register(BuiltInRegistries.ITEM, itemKey,
				new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		return block;
	}

	public static final Block TRAP = registerBlock("trap", TrapBlock::new,
			BlockBehaviour.Properties.of().noCollision().strength(0.5F).noOcclusion().pushReaction(PushReaction.POPPED));
	public static final Block LANDMINE = registerBlock("landmine", LandmineBlock::new,
			BlockBehaviour.Properties.of().noCollision().noOcclusion().noLootTable().strength(-1F, 3600000F).noTerrainParticles()
					.pushReaction(PushReaction.IMMOVEABLE));
	public static final Item GRAPPLING_HOOK = Registry.register(BuiltInRegistries.ITEM,
			ResourceKey.create(Registries.ITEM, Mayhem.id("grappling_hook")), new GrapplingHookItem(new Item.Properties()
					.stacksTo(1).setId(ResourceKey.create(Registries.ITEM, Mayhem.id("grappling_hook")))));

	public static final ResourceKey<Recipe<?>> TRAP_RECIPE = ResourceKey.create(Registries.RECIPE, Mayhem.id("trap"));
	public static final ResourceKey<Recipe<?>> LANDMINE_RECIPE = ResourceKey.create(Registries.RECIPE, Mayhem.id("landmine"));

	private static final ThreadLocal<ServerPlayer> DEVICE = new ThreadLocal<>();
	private static final Map<UUID, List<Turret>> TURRETS = ServerMemory.map();

	private Engineer() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Engineer::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			List<Turret> turrets = TURRETS.remove(handler.player.getUUID());
			if (turrets != null) {
				turrets.forEach(Turret::discard);
			}
		});
	}

	public static void init() {
		ModItems.register();
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		TURRETS.values().forEach(list -> list.removeIf(Turret::isRemoved));
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			grantRecipe(player, ModAttributes.TRAP_RECIPE, TRAP_RECIPE);
			grantRecipe(player, ModAttributes.LANDMINE_RECIPE, LANDMINE_RECIPE);
			if (server.getTickCount() % 40 == 0) {
				showMines(player);
			}
		}
	}

	private static void grantRecipe(ServerPlayer player, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute,
			ResourceKey<Recipe<?>> key) {
		if (ModAttributes.value(player, attribute) <= 0 || player.getRecipeBook().contains(key)) {
			return;
		}
		player.level().getServer().getRecipeManager().byKey(key).ifPresent(holder -> player.awardRecipes(List.of(holder)));
	}

	/** 설치자에게만 자기 지뢰 위치를 작은 입자로 보여 준다. */
	private static void showMines(ServerPlayer player) {
		Mines mines = Mines.get(player.level());
		for (Map.Entry<Long, UUID> entry : mines.owners.entrySet()) {
			if (!entry.getValue().equals(player.getUUID())) {
				continue;
			}
			BlockPos pos = BlockPos.of(entry.getKey());
			if (pos.distSqr(player.blockPosition()) < 48 * 48) {
				player.level().sendParticles(player, net.minecraft.core.particles.DustParticleOptions.REDSTONE, true, false,
						pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, 2, 0.15, 0, 0.15, 0);
			}
		}
	}

	/** 덫·지뢰 제작 가능 여부(mixin/CraftingMenuRecipeMixin) */
	public static boolean canCraft(net.minecraft.world.entity.player.Player player, ItemStack result) {
		if (result.is(TRAP.asItem())) {
			return ModAttributes.value(player, ModAttributes.TRAP_RECIPE) > 0;
		}
		if (result.is(LANDMINE.asItem())) {
			return ModAttributes.value(player, ModAttributes.LANDMINE_RECIPE) > 0;
		}
		return true;
	}

	public static int slots(ServerPlayer player, int base) {
		return base + (int) Math.round(ModAttributes.value(player, ModAttributes.DEVICE_SLOTS));
	}

	/** 장치 피해(지뢰 폭발 중) 보정 */
	public static float modify(LivingEntity target, DamageSource source, float amount) {
		ServerPlayer owner = DEVICE.get();
		if (owner != null && source.is(DamageTypeTags.IS_EXPLOSION)) {
			return amount * (1 + (float) ModAttributes.value(owner, ModAttributes.DEVICE_DAMAGE));
		}
		return amount;
	}

	/** 기술자 2: 자기 폭발 면역 */
	public static boolean ownExplosion(LivingEntity target, DamageSource source) {
		return target instanceof ServerPlayer player && source.is(DamageTypeTags.IS_EXPLOSION)
				&& (source.getEntity() == player || DEVICE.get() == player)
				&& ModAttributes.value(player, ModAttributes.OWN_EXPLOSION_IMMUNE) > 0;
	}

	/** 지뢰 폭발(블록을 부수지 않음). 설치자가 접속해 있으면 설치자의 폭발로 친다. */
	public static void detonate(ServerLevel level, BlockPos pos, UUID owner) {
		Mines.get(level).remove(pos);
		level.removeBlock(pos, false);
		ServerPlayer player = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
		DEVICE.set(player);
		try {
			level.explode(player, pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, MINE_POWER, false,
					Level.ExplosionInteraction.NONE);
			level.sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 12, 0.6, 0.2, 0.6, 0);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 16, 0.8, 0.4, 0.8, 0.02);
		} finally {
			DEVICE.remove();
		}
	}

	/** 휴대용 포탑: 바라보는 곳(최대 5칸)에 설치 */
	public static boolean turret(Skill.Context c) {
		ServerPlayer player = c.player();
		Vec3 eye = player.getEyePosition();
		BlockHitResult hit = player.level().clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(5)),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Vec3 at = hit.getType() == HitResult.Type.MISS ? player.position().add(player.getLookAngle().multiply(1.5, 0, 1.5))
				: hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i()).scale(0.5));
		List<Turret> turrets = TURRETS.computeIfAbsent(player.getUUID(), id -> new ArrayList<>());
		// 기술자 4(2026-12-13 편집기 메모): 한 번 시전에 칸 수만큼(기본 1, 4시너지 2) 나란히 설치하고 이전 포탑은 지운다
		turrets.forEach(Turret::discard);
		turrets.clear();
		int count = slots(player, TURRET_BASE);
		Vec3 side = new Vec3(-player.getLookAngle().z, 0, player.getLookAngle().x);
		side = side.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : side.normalize();
		for (int i = 0; i < count; i++) {
			Vec3 spot = at.add(side.scale((i - (count - 1) / 2.0) * 1.2));
			turrets.add(Turret.place(player, spot, (int) Math.round(Turret.LIFETIME * Math.max(1, c.power()))));
			player.level().sendParticles(ParticleTypes.CLOUD, spot.x, spot.y + 0.4, spot.z, 8, 0.3, 0.2, 0.3, 0.02);
		}
		Skills.sound(player, ModSounds.SKILL_TURRET, 1F);
		return true;
	}

	/** 불붙은 TNT 던지기(주인 = 시전자) */
	public static boolean tntToss(Skill.Context c) {
		ServerPlayer player = c.player();
		Vec3 eye = player.getEyePosition();
		PrimedTnt tnt = new PrimedTnt(player.level(), eye.x, eye.y - 0.3, eye.z, player);
		tnt.setFuse(TNT_FUSE);
		tnt.setDeltaMovement(player.getLookAngle().scale(1.1).add(0, 0.25, 0));
		player.level().addFreshEntity(tnt);
		player.level().sendParticles(ParticleTypes.SMOKE, eye.x, eye.y - 0.3, eye.z, 8, 0.15, 0.15, 0.15, 0.03);
		Skills.sound(player, ModSounds.SKILL_TNT_TOSS, 1F);
		return true;
	}

	/**
	 * 갈고리 총: 맞힌 블록 또는 생명체 쪽으로 끌려간다. 플레이어 이동은 클라이언트가 계산하므로
	 * 속도를 바꾼 뒤 이동 패킷을 보내야 한다(빠지면 아무 일도 일어나지 않는다 — 0.13.0 버그).
	 * @return 걸렸으면 true(빗나가면 재사용 대기 없음)
	 */
	public static boolean grapple(ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(GrapplingHookItem.RANGE));
		BlockHitResult blockHit = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Vec3 target = blockHit.getType() == HitResult.Type.MISS ? null : blockHit.getLocation();
		Vec3 reach = target == null ? end : target;
		net.minecraft.world.phys.EntityHitResult entityHit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(
				player, eye, reach, player.getBoundingBox().expandTowards(reach.subtract(eye)).inflate(1),
				e -> e instanceof net.minecraft.world.entity.LivingEntity && e.isAlive() && !e.isSpectator() && e != player,
				eye.distanceToSqr(reach));
		if (entityHit != null) {
			target = entityHit.getEntity().getBoundingBox().getCenter();
		}
		if (target == null) {
			return false;
		}
		Vec3 delta = target.subtract(player.position());
		double speed = Math.min(2.6, 0.6 + delta.length() * 0.12);
		player.setDeltaMovement(delta.normalize().scale(speed).add(0, 0.35, 0));
		player.needsSync = true;
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(player));
		FallGuard.protect(player);
		int steps = (int) Math.ceil(delta.length() * 2);
		for (int i = 0; i < steps; i++) {
			Vec3 p = eye.add(target.subtract(eye).scale(i / (double) steps));
			player.level().sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 1, 0, 0, 0, 0);
		}
		Skills.sound(player, ModSounds.SKILL_GRAPPLE, 1F);
		// 밧줄: 걸린 지점에 고정, 손(따라가는 대상)에서 뻗는다
		com.mayhem.fx.SkillFx.spawn(player.level(), target, "grapple", 0.3F, 14, player);
		player.level().sendParticles(ParticleTypes.CRIT, target.x, target.y, target.z, 8, 0.15, 0.15, 0.15, 0.2);
		return true;
	}

	/** 지뢰 설치 기록(차원별, 위치 → 설치자). 설치자별 상한을 넘으면 가장 오래된 지뢰를 없앤다. */
	public static final class Mines extends SavedData {
		private record Entry(long pos, UUID owner) {
			static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
					Codec.LONG.fieldOf("pos").forGetter(Entry::pos),
					UUIDUtil.CODEC.fieldOf("owner").forGetter(Entry::owner)).apply(i, Entry::new));
		}

		public static final Codec<Mines> CODEC = Entry.CODEC.listOf().xmap(Mines::new,
				mines -> mines.owners.entrySet().stream().map(e -> new Entry(e.getKey(), e.getValue())).toList());
		public static final SavedDataType<Mines> TYPE = new SavedDataType<>(Mayhem.id("landmines"), Mines::new, CODEC,
				DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

		/** 설치 순서 유지 */
		private final LinkedHashMap<Long, UUID> owners = new LinkedHashMap<>();
		private ServerLevel level;

		private Mines() {
		}

		private Mines(List<Entry> entries) {
			entries.forEach(e -> owners.put(e.pos(), e.owner()));
		}

		public static Mines get(ServerLevel level) {
			Mines mines = level.getDataStorage().computeIfAbsent(TYPE);
			mines.level = level;
			return mines;
		}

		public UUID owner(BlockPos pos) {
			return owners.get(pos.asLong());
		}

		public void remove(BlockPos pos) {
			if (owners.remove(pos.asLong()) != null) {
				setDirty();
			}
		}

		public void put(BlockPos pos, UUID owner) {
			owners.put(pos.asLong(), owner);
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
			int cap = player == null ? MINE_BASE : slots(player, MINE_BASE);
			List<Long> mine = owners.entrySet().stream().filter(e -> e.getValue().equals(owner)).map(Map.Entry::getKey).toList();
			for (int i = 0; i < mine.size() - cap; i++) {
				BlockPos old = BlockPos.of(mine.get(i));
				owners.remove(mine.get(i));
				if (level.getBlockState(old).is(LANDMINE)) {
					level.removeBlock(old, false);
				}
			}
			setDirty();
		}
	}
}