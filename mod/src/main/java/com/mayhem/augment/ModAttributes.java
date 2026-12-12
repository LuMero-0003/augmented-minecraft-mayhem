package com.mayhem.augment;

import com.mayhem.Mayhem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;

/**
 * 2026-12-12 반영분(야생·종족·검사·나무꾼·방랑자 등)의 플레이어 속성. 값의 뜻은 각 기능 클래스 문서를 본다.
 * 클라이언트가 이동을 계산하는 속성(벽 타기·거미줄·가라앉기·종족 단점 제거)은 동기화한다.
 */
public final class ModAttributes {
	private static final List<Holder<Attribute>> ALL = new ArrayList<>();

	// 채굴·나무
	public static final Holder<Attribute> AREA_MINE = server("area_mine", 1);
	public static final Holder<Attribute> TREE_FELL = server("tree_fell", 512);
	public static final Holder<Attribute> MIDAS = server("midas", 1);
	public static final Holder<Attribute> PICKAXE_UNBREAKABLE = server("pickaxe_unbreakable", 1);
	// 전투
	public static final Holder<Attribute> AIR_SWEEP = server("air_sweep", 1);
	public static final Holder<Attribute> LIGHTNING_IMMUNE = server("lightning_immune", 1);
	public static final Holder<Attribute> RETALIATION = server("retaliation", 10);
	public static final Holder<Attribute> AXE_THROW = server("axe_throw", 10);
	public static final Holder<Attribute> BLOCK_ABSORB = server("block_absorb", 20);
	public static final Holder<Attribute> SHIELD_UNBREAKABLE = server("shield_unbreakable", 1);
	public static final Holder<Attribute> PRIMITIVE = server("primitive", 1);
	// 야생
	public static final Holder<Attribute> FOOD_SAFE = server("food_safe", 1);
	public static final Holder<Attribute> FOOD_SATURATION = server("food_saturation", 10);
	public static final Holder<Attribute> NATURE_IMMUNE = server("nature_immune", 1);
	public static final Holder<Attribute> BLIND_IMMUNE = server("blind_immune", 1);
	// 종족
	public static final Holder<Attribute> RACE_PEACE = server("race_peace", 1);
	public static final Holder<Attribute> RACE_NO_DRAWBACK = synced("race_no_drawback", 1);
	public static final Holder<Attribute> SNOW_TRAIL = server("snow_trail", 16);
	public static final Holder<Attribute> FIRE_WEAKNESS = server("fire_weakness", 10);
	public static final Holder<Attribute> WATER_WEAKNESS = server("water_weakness", 20);
	public static final Holder<Attribute> WALL_CLIMB = synced("wall_climb", 1);
	public static final Holder<Attribute> WEB_IMMUNE = synced("web_immune", 1);
	public static final Holder<Attribute> DEATH_EXPLOSION = server("death_explosion", 1);
	public static final Holder<Attribute> HEAVY = synced("heavy", 1);
	// 기타
	public static final Holder<Attribute> POTION_DICE = server("potion_dice", 1);
	public static final Holder<Attribute> SPECIAL_FISH = server("special_fish", 1);
	public static final Holder<Attribute> SELL_GOLD = server("sell_gold", 1);
	public static final Holder<Attribute> SELL_FISH = server("sell_fish", 1);
	/** 강태공: 입질까지 걸리는 시간 감소(초, 바닐라 미끼 인챈트 1레벨 = 5초와 같은 단위) */
	public static final Holder<Attribute> FISHING_LURE = server("fishing_lure", 30);
	/** 낚시꾼 시너지: 낚을 때마다 증강 경험치 = 광석 경험치(xp_rules.ore_mined) × 값 */
	public static final Holder<Attribute> FISHING_XP = server("fishing_xp", 10);
	public static final Holder<Attribute> COLLECTOR = server("collector", 10);
	public static final Holder<Attribute> STRUCTURE_XP = server("structure_xp", 1000);
	public static final Holder<Attribute> WANDERER_RADIUS_CUT = server("wanderer_radius_cut", 1000);
	public static final Holder<Attribute> WANDERER_UNLIMITED = server("wanderer_unlimited", 1);
	// 2026-12-13: 치명타·증강 피해(combat/Crits·AugmentDamage)
	/** 치명타 확률(기본 0.2) */
	public static final Holder<Attribute> CRIT_CHANCE = withDefault("crit_chance", 0.2, 1);
	/** 치명타 피해 배율(기본 1.5) */
	public static final Holder<Attribute> CRIT_DAMAGE = withDefault("crit_damage", 1.5, 10);
	/** 증강 피해 증가(배율 +) */
	public static final Holder<Attribute> AUGMENT_DAMAGE = server("augment_damage", 10);
	/** 쌍검: 추가 타격 피해 비율 */
	public static final Holder<Attribute> DUAL_BLADES = server("dual_blades", 2);
	// 신비
	public static final Holder<Attribute> DODGE = server("dodge", 0.9);
	public static final Holder<Attribute> MYSTIC_UPGRADE = server("mystic_upgrade", 1);
	public static final Holder<Attribute> PHOENIX = server("phoenix", 1);
	// 화염술사
	public static final Holder<Attribute> FIRE_RESIST = server("fire_resist", 1);
	public static final Holder<Attribute> FIRE_DURATION = server("fire_duration", 60);
	public static final Holder<Attribute> BURNING_BONUS = server("burning_bonus", 10);
	// 소환사
	public static final Holder<Attribute> SUMMON_HEALTH = server("summon_health", 10);
	public static final Holder<Attribute> SUMMON_DAMAGE = server("summon_damage", 10);
	public static final Holder<Attribute> SUMMON_RESPAWN_CUT = server("summon_respawn_cut", 6000);
	// 음악가
	public static final Holder<Attribute> MUSICIAN_SPEED = server("musician_speed", 2);
	public static final Holder<Attribute> MUSICIAN_HEAL = server("musician_heal", 20);
	public static final Holder<Attribute> MUSICIAN_DEBUFF = server("musician_debuff", 1);
	public static final Holder<Attribute> MUSICIAN_WEAKEN = server("musician_weaken", 1);
	// 치트 배틀로얄 3단계·상인 4단계
	public static final Holder<Attribute> CHEAT_REVEAL = server("cheat_reveal", 1);
	public static final Holder<Attribute> MERCHANT_SPECIAL = server("merchant_special", 1);
	/** 상태창!(치트, 2026-12-12): >0이면 커서 근처 대상의 체력·방어력을 머리 위에 표시(클라이언트 StatusWindowClient). */
	public static final Holder<Attribute> STATUS_WINDOW = synced("status_window", 1);

	private ModAttributes() {
	}

	private static Holder<Attribute> server(String name, double max) {
		return register(name, new RangedAttribute("attribute.name.mayhem." + name, 0.0, 0.0, max));
	}

	private static Holder<Attribute> withDefault(String name, double base, double max) {
		return register(name, new RangedAttribute("attribute.name.mayhem." + name, base, 0.0, max));
	}

	private static Holder<Attribute> synced(String name, double max) {
		return register(name, new RangedAttribute("attribute.name.mayhem." + name, 0.0, 0.0, max).setSyncable(true));
	}

	private static Holder<Attribute> register(String name, Attribute attribute) {
		Holder<Attribute> holder = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE, Mayhem.id(name), attribute);
		ALL.add(holder);
		return holder;
	}

	/** PlayerAttributesMixin에서 호출 */
	public static void addTo(AttributeSupplier.Builder builder) {
		ALL.forEach(builder::add);
	}

	public static double value(net.minecraft.world.entity.LivingEntity entity, Holder<Attribute> attribute) {
		var instance = entity.getAttribute(attribute);
		return instance == null ? 0 : instance.getValue();
	}

	/** 종족 증강 단점이 켜져 있는지(종족 시너지 4단계가 없으면 true) */
	public static boolean drawback(net.minecraft.world.entity.LivingEntity entity) {
		return value(entity, RACE_NO_DRAWBACK) <= 0;
	}

	public static void init() {
	}
}
