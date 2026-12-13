package com.mayhem.skill;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentRegistry;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.CombatTracker;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * 액티브 보관함(2026-12-12): 액티브 증강 수는 제한이 없고, 그중 3개만 슬롯(키 R/V/Z)에 장착한다. 나머지는 보관함에 있어 쓰지 않는다.
 * <ul>
 * <li>새로 얻은 액티브는 첫 빈 슬롯에, 빈 슬롯이 없으면 보관함으로 간다({@code known}에 없는 보유 액티브를 볼 때 배치).</li>
 * <li>교체·해제는 {@link #move}만 통해 한다. 전투 중({@link CombatTracker#inCombat})이거나 옮겨지는 액티브(밀려나는 것 포함)가
 * 쿨다운 중이면 거부한다.</li>
 * <li>저장: 플레이어 첨부 {@code mayhem:active_loadout}(game_id가 다르면 새로 시작, 사망 시 유지). 이 첨부가 없던 기존 데이터는
 * 획득 순서대로 앞 3개를 슬롯에 둔다(이전 규칙과 같은 결과).</li>
 * </ul>
 */
public final class ActiveLoadout {
	/** 최대 칸 수. 4번째 칸은 무한의 건틀릿({@code mayhem:extra_active_slot})이 있을 때만 쓴다(2026-12-14). */
	public static final int SLOTS = SkillService.MAX_ACTIVE_SLOTS;
	public static final int BASE_SLOTS = 3;

	/** 이 플레이어가 쓸 수 있는 칸 수 */
	public static int slotCount(ServerPlayer player) {
		return com.mayhem.augment.ModAttributes.value(player, com.mayhem.augment.ModAttributes.EXTRA_ACTIVE_SLOT) > 0 ? SLOTS : BASE_SLOTS;
	}

	public record Data(int gameId, List<String> slots, Set<Identifier> known) {
		static final Codec<Data> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.INT.optionalFieldOf("game_id", 0).forGetter(Data::gameId),
				Codec.STRING.listOf().optionalFieldOf("slots", List.of()).forGetter(Data::slots),
				Identifier.CODEC.listOf().<Set<Identifier>>xmap(LinkedHashSet::new, List::copyOf)
						.optionalFieldOf("known", Set.of()).forGetter(Data::known)
		).apply(instance, Data::new));
	}

	public static final AttachmentType<Data> ATTACHMENT = AttachmentRegistry.<Data>builder()
			.persistent(Data.CODEC).copyOnDeath().buildAndRegister(Mayhem.id("active_loadout"));

	public enum Result {
		OK, NOT_OWNED, IN_COMBAT, COOLDOWN, INVALID
	}

	private ActiveLoadout() {
	}

	/** 보유 액티브 증강(획득 순). */
	public static List<Identifier> ownedActives(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		List<Identifier> list = new ArrayList<>();
		for (Identifier id : AugmentService.data(player).owned().keySet()) {
			if (AugmentRegistry.get(server, id).map(def -> def.isActive()).orElse(false)) {
				list.add(id);
			}
		}
		return list;
	}

	/** 슬롯 3칸(빈 칸 null). 보유가 바뀌었으면 정리·새 액티브 배치 후 저장한다. */
	public static @Nullable Identifier[] slots(ServerPlayer player) {
		List<Identifier> owned = ownedActives(player);
		int gameId = AugmentService.data(player).gameId();
		Data data = player.getAttached(ATTACHMENT);
		int count = slotCount(player);
		Identifier[] slots = new Identifier[count];
		Set<Identifier> known = new LinkedHashSet<>();
		if (data != null && data.gameId() == gameId) {
			for (int i = 0; i < Math.min(count, data.slots().size()); i++) {
				Identifier id = data.slots().get(i).isEmpty() ? null : Identifier.tryParse(data.slots().get(i));
				slots[i] = id != null && owned.contains(id) ? id : null;
			}
			data.known().stream().filter(owned::contains).forEach(known::add);
		}
		for (Identifier id : owned) {
			if (known.add(id) && !Arrays.asList(slots).contains(id)) {
				for (int i = 0; i < count; i++) {
					if (slots[i] == null) {
						slots[i] = id;
						break;
					}
				}
			}
		}
		Data updated = new Data(gameId, encode(slots), known);
		if (!updated.equals(data)) {
			player.setAttached(ATTACHMENT, updated);
		}
		return slots;
	}

	/** 보관함 = 슬롯에 없는 보유 액티브(획득 순). */
	public static List<Identifier> storage(ServerPlayer player) {
		List<Identifier> equipped = Arrays.asList(slots(player));
		return ownedActives(player).stream().filter(id -> !equipped.contains(id)).toList();
	}

	/**
	 * slot 0~2: 그 칸에 장착(다른 칸에서 왔으면 교환, 보관함에서 왔으면 원래 것은 보관함으로). slot -1: 보관함으로 뺀다.
	 */
	public static Result move(ServerPlayer player, Identifier augment, int slot) {
		if (slot < -1 || slot >= slotCount(player)) {
			return Result.INVALID;
		}
		if (!ownedActives(player).contains(augment)) {
			return Result.NOT_OWNED;
		}
		Identifier[] slots = slots(player);
		int from = Arrays.asList(slots).indexOf(augment);
		if (slot == -1 ? from < 0 : Objects.equals(slots[slot], augment)) {
			return Result.OK;
		}
		if (CombatTracker.inCombat(player)) {
			return Result.IN_COMBAT;
		}
		Identifier displaced = slot >= 0 ? slots[slot] : null;
		if (SkillService.onCooldown(player, augment) || displaced != null && SkillService.onCooldown(player, displaced)) {
			return Result.COOLDOWN;
		}
		if (slot == -1) {
			slots[from] = null;
		} else {
			slots[slot] = augment;
			if (from >= 0) {
				slots[from] = displaced;
			}
		}
		Data data = player.getAttached(ATTACHMENT);
		player.setAttached(ATTACHMENT, new Data(AugmentService.data(player).gameId(), encode(slots),
				data == null ? Set.of() : data.known()));
		Mayhem.LOGGER.debug("{} active loadout {} -> slot {}", player.getPlainTextName(), augment, slot);
		SkillService.sync(player);
		return Result.OK;
	}

	private static List<String> encode(@Nullable Identifier[] slots) {
		return Arrays.stream(slots).map(id -> id == null ? "" : id.toString()).toList();
	}
}
