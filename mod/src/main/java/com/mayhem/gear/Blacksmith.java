package com.mayhem.gear;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.item.ModItems;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;

/**
 * 대장장이 시너지·증강(서버 전용).
 * <ul>
 * <li>{@code durability_saving}: 내구도가 줄 때마다 그 확률로 1씩 무시(바닐라 내구성 뒤, {@code mixin/ItemDurabilityMixin}).</li>
 * <li>{@code anvil_protect}: 모루가 손상되지 않음({@code mixin/AnvilMenuMixin}), {@code anvil_repair_discount}: 모루 수리 비용 할인율
 * (재료 수리·인챈트 없는 같은 장비 합치기. 마법부여사 할인은 그 밖의 모루 작업에만).</li>
 * <li>{@code auto_repair}: 손·갑옷 칸 장비 내구도가 {@link #AUTO_REPAIR_THRESHOLD} 이하로 남으면 인벤토리의 수리 재료 1개로 1/4 수리.</li>
 * <li>{@code steel_smelting}: 용광로에서 철 주괴 → 강철 주괴(바닐라 레시피 {@code mayhem:steel_ingot_from_blasting}).
 * 그 용광로를 마지막으로 연 플레이어가 이 속성을 갖고 연료 칸에 {@link #STEEL_FUELS}가 있을 때만 구워진다.</li>
 * </ul>
 */
public final class Blacksmith {
	public static final Holder<Attribute> DURABILITY_SAVING = attribute("durability_saving", 0.95);
	public static final Holder<Attribute> ANVIL_PROTECT = attribute("anvil_protect", 1);
	public static final Holder<Attribute> REPAIR_DISCOUNT = attribute("anvil_repair_discount", 0.9);
	public static final Holder<Attribute> AUTO_REPAIR = attribute("auto_repair", 1);
	public static final Holder<Attribute> STEEL = attribute("steel_smelting", 1);
	public static final TagKey<Item> STEEL_FUELS = TagKey.create(Registries.ITEM, Mayhem.id("steel_fuels"));
	public static final double AUTO_REPAIR_THRESHOLD = 0.1;
	public static final int PERIOD = 20;
	private static final EquipmentSlot[] REPAIR_SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
			EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	/** 용광로 위치 → 마지막으로 연 플레이어(메모리) */
	private static final Map<GlobalPos, UUID> FURNACE_USERS = ServerMemory.map();

	private Blacksmith() {
	}

	private static Holder<Attribute> attribute(String name, double max) {
		return Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE, Mayhem.id(name),
				new RangedAttribute("attribute.name.mayhem." + name, 0.0, 0.0, max));
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD == 0) {
				server.getPlayerList().getPlayers().forEach(Blacksmith::autoRepair);
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level instanceof ServerLevel serverLevel && level.getBlockState(hit.getBlockPos()).is(Blocks.BLAST_FURNACE)) {
				FURNACE_USERS.put(GlobalPos.of(serverLevel.dimension(), hit.getBlockPos().immutable()), player.getUUID());
			}
			return InteractionResult.PASS;
		});
	}

	/** 내구도 소모량에서 확률로 덜어낸다. */
	public static int saveDurability(int amount, @Nullable ServerPlayer player, RandomSource random) {
		if (player == null || amount <= 0) {
			return amount;
		}
		double chance = player.getAttributeValue(DURABILITY_SAVING);
		if (chance <= 0) {
			return amount;
		}
		int result = amount;
		for (int i = 0; i < amount; i++) {
			if (random.nextDouble() < chance) {
				result--;
			}
		}
		return result;
	}

	public static boolean protectsAnvil(Player player) {
		return player instanceof ServerPlayer serverPlayer && serverPlayer.getAttributeValue(ANVIL_PROTECT) > 0;
	}

	/** 모루 작업이 수리인지: 오른쪽이 수리 재료이거나, 인챈트 없는 같은 아이템 */
	public static boolean isRepair(ItemStack left, ItemStack right) {
		if (left.isEmpty() || right.isEmpty() || !left.isDamageableItem()) {
			return false;
		}
		return left.isValidRepairItem(right) || (left.is(right.getItem()) && !right.isEnchanted());
	}

	/** 수리면 대장장이 할인, 아니면 마법부여사 할인 */
	public static int anvilCost(Player player, ItemStack left, ItemStack right, int cost) {
		if (!isRepair(left, right)) {
			return com.mayhem.enchant.Enchanting.anvilCost(player, cost);
		}
		if (!(player instanceof ServerPlayer serverPlayer) || cost <= 0) {
			return cost;
		}
		double d = serverPlayer.getAttributeValue(REPAIR_DISCOUNT);
		return d <= 0 ? cost : Math.max(1, (int) Math.round(cost * (1 - d)));
	}

	/** 자동 수리: 수리한 칸 수 */
	public static int autoRepair(ServerPlayer player) {
		if (player.getAttributeValue(AUTO_REPAIR) <= 0 || player.isSpectator()) {
			return 0;
		}
		int repaired = 0;
		for (EquipmentSlot slot : REPAIR_SLOTS) {
			ItemStack stack = player.getItemBySlot(slot);
			if (stack.isEmpty() || !stack.isDamageableItem() || stack.getMaxDamage() <= 0) {
				continue;
			}
			int left = stack.getMaxDamage() - stack.getDamageValue();
			if (left > stack.getMaxDamage() * AUTO_REPAIR_THRESHOLD) {
				continue;
			}
			ItemStack material = findMaterial(player.getInventory(), stack);
			if (material == null) {
				continue;
			}
			material.shrink(1);
			stack.setDamageValue(Math.max(0, stack.getDamageValue() - Math.max(1, stack.getMaxDamage() / 4)));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_USE,
					SoundSource.PLAYERS, 0.4F, 1.4F);
			player.sendSystemMessage(Component.translatable("mayhem.blacksmith.auto_repair", stack.getHoverName()), true);
			repaired++;
		}
		return repaired;
	}

	@Nullable
	private static ItemStack findMaterial(Inventory inventory, ItemStack target) {
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack candidate = inventory.getItem(i);
			if (!candidate.isEmpty() && candidate != target && target.isValidRepairItem(candidate)) {
				return candidate;
			}
		}
		return null;
	}

	/** 강철 굽기 허용 여부(용광로 주인·연료) */
	public static boolean canSmeltSteel(ServerLevel level, BlockPos pos, ItemStack fuel) {
		UUID user = FURNACE_USERS.get(GlobalPos.of(level.dimension(), pos));
		ServerPlayer player = user == null ? null : level.getServer().getPlayerList().getPlayer(user);
		return player != null && player.getAttributeValue(STEEL) > 0 && fuel.is(STEEL_FUELS);
	}

	public static boolean canSmeltSteel(ServerPlayer player, ItemStack fuel) {
		return player.getAttributeValue(STEEL) > 0 && fuel.is(STEEL_FUELS);
	}

	public static boolean isSteelInput(ItemStack input) {
		return input.is(Items.IRON_INGOT);
	}

	public static Item steelIngot() {
		return ModItems.STEEL_INGOT;
	}

	public static void init() {
	}
}
