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

	// 몬스터: 치트 3단계, 근처 정예 생성 확률 ×(1 + 값), 보호 시간 무시(monster/Elites)
	public static final Holder<Attribute> ELITE_ATTRACT = server("elite_attract", 10);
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
	public static final Holder<Attribute> CRIT_CHANCE = syncedDefault("crit_chance", 0.1, 5);
	/** 치명타 피해 배율(기본 1.5) */
	public static final Holder<Attribute> CRIT_DAMAGE = syncedDefault("crit_damage", 1.5, 10);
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

	// ---- 2026-12-13 반영분 ----
	// 냉기술사·얼음과 불의 춤(combat/Frost)
	public static final Holder<Attribute> FREEZE_RESIST = server("freeze_resist", 1);
	public static final Holder<Attribute> FREEZE_BOOST = server("freeze_boost", 3);
	public static final Holder<Attribute> FROZEN_ARMOR_PIERCE = server("frozen_armor_pierce", 30);
	public static final Holder<Attribute> OWN_FIRE_DAMAGE = server("own_fire_damage", 10);
	public static final Holder<Attribute> ICE_PATH = server("ice_path", 8);
	// 음악가(music/MusicSkills)
	public static final Holder<Attribute> LULLABY = server("lullaby", 32);
	/** 떠돌이 음유시인: 리라 연주 중 반경(칸) */
	public static final Holder<Attribute> BARD = server("bard", 32);
	// 성직자(combat/Cleric)
	public static final Holder<Attribute> HEAL_RECEIVED = server("heal_received", 5);
	public static final Holder<Attribute> HEAL_GIVEN = server("heal_given", 5);
	public static final Holder<Attribute> HEAL_ABSORB = server("heal_absorb", 20);
	public static final Holder<Attribute> UNDEAD_DAMAGE = server("undead_damage", 10);
	/** 퇴마사(배틀로얄): 언데드 종족 증강을 가진 플레이어에게 주는 피해 + */
	public static final Holder<Attribute> UNDEAD_RACE_DAMAGE = server("undead_race_damage", 10);
	public static final Holder<Attribute> DIVINE_WILL = server("divine_will", 1);
	public static final Holder<Attribute> HOLY_WATER = server("holy_water", 1);
	// 사냥꾼(combat/Hunter)
	public static final Holder<Attribute> LOOT_REROLL = server("loot_reroll", 5);
	public static final Holder<Attribute> TANNER = server("tanner", 5);
	public static final Holder<Attribute> HUNTER_STREAK = server("hunter_streak", 1);
	public static final Holder<Attribute> ELITE_FRAGMENT = server("elite_fragment", 10);
	public static final Holder<Attribute> TRACKER_EYE = server("tracker_eye", 60);
	public static final Holder<Attribute> TAXIDERMIST = server("taxidermist", 1);
	public static final Holder<Attribute> TRAP_RECIPE = server("trap_recipe", 1);
	// 기술자(combat/Engineer)
	public static final Holder<Attribute> OWN_EXPLOSION_IMMUNE = server("own_explosion_immune", 1);
	public static final Holder<Attribute> DEVICE_DAMAGE = server("device_damage", 10);
	public static final Holder<Attribute> DEVICE_SLOTS = server("device_slots", 10);
	public static final Holder<Attribute> LANDMINE_RECIPE = server("landmine_recipe", 1);
	// 상인(shop/Merchant)
	public static final Holder<Attribute> TRADE_DISCOUNT = server("trade_discount", 0.9);
	public static final Holder<Attribute> FRAGMENT_INTEREST = server("fragment_interest", 10);
	// 암살자·천둥
	public static final Holder<Attribute> BACKSTAB_POISON = server("backstab_poison", 30);
	public static final Holder<Attribute> STATIC_CHARGE = server("static_charge", 100);
	// 농부·나무꾼·방랑자
	public static final Holder<Attribute> HARVEST_DOUBLE = server("harvest_double", 1);
	public static final Holder<Attribute> SCARECROW = server("scarecrow", 64);
	public static final Holder<Attribute> ARBOR_DAY = server("arbor_day", 1);
	public static final Holder<Attribute> BOOMERANG_AXE = server("boomerang_axe", 1);
	public static final Holder<Attribute> BIOME_XP = server("biome_xp", 1000);
	public static final Holder<Attribute> CAMP_SPAWN = server("camp_spawn", 1);
	// 신비·시너지 없음
	public static final Holder<Attribute> KEEP_HOTBAR = server("keep_hotbar", 1);
	/** 대기만성: 획득 뒤 오른 증강 레벨당 최대 체력(augment/LateBloomer) */
	public static final Holder<Attribute> LATE_BLOOMER = server("late_bloomer", 10);

	// ---- 2026-12-13 시너지 없는 증강 50종(augment/SimplePassives, combat/DamageMods) ----
	public static final Holder<Attribute> FURNACE_MASTER = server("furnace_master", 1);
	public static final Holder<Attribute> KEEP_XP = server("keep_xp", 1);
	public static final Holder<Attribute> KEEP_INVENTORY = server("keep_inventory", 1);
	public static final Holder<Attribute> EXTRA_LOG = server("extra_log", 1);
	public static final Holder<Attribute> HARVEST_HAND = server("harvest_hand", 1);
	public static final Holder<Attribute> HOMING = server("homing", 1);
	public static final Holder<Attribute> SIXTH_SENSE = server("sixth_sense", 64);
	public static final Holder<Attribute> MAGNET = server("magnet", 16);
	public static final Holder<Attribute> MINERS_LAMP = server("miners_lamp", 15);
	public static final Holder<Attribute> RESPAWN_BONUS = server("respawn_bonus", 60);
	public static final Holder<Attribute> DEEP_SLEEP = server("deep_sleep", 600);
	public static final Holder<Attribute> MEAT_LOVER = server("meat_lover", 60);
	public static final Holder<Attribute> EXPLOSION_RESIST = server("explosion_resist", 1);
	public static final Holder<Attribute> PROJECTILE_RESIST = server("projectile_resist", 1);
	public static final Holder<Attribute> SNEAK_GUARD = server("sneak_guard", 1);
	public static final Holder<Attribute> HUNGER_GUARD = server("hunger_guard", 1);
	public static final Holder<Attribute> COMBO_STRIKE = server("combo_strike", 1);
	public static final Holder<Attribute> FIRST_STRIKE = server("first_strike", 10);
	public static final Holder<Attribute> SHIELD_COUNTER = server("shield_counter", 40);
	public static final Holder<Attribute> XP_BONUS = server("xp_bonus", 10);
	/** 경험 증폭: 게임 플레이로 얻는 증강 경험치 + (AugmentService.earnXp) */
	public static final Holder<Attribute> AUGMENT_XP_BONUS = server("augment_xp_bonus", 10);
	public static final Holder<Attribute> ANTIDOTE = server("antidote", 1);
	public static final Holder<Attribute> AERIAL_SHOT = server("aerial_shot", 10);
	public static final Holder<Attribute> QUICK_RECOVERY = server("quick_recovery", 60);
	public static final Holder<Attribute> EXECUTION = server("execution", 10);
	public static final Holder<Attribute> GIANT_SLAYER = server("giant_slayer", 10);
	public static final Holder<Attribute> DAMAGE_DEALT = server("damage_dealt", 10);
	public static final Holder<Attribute> DAMAGE_TAKEN = server("damage_taken", 10);
	public static final Holder<Attribute> SHIELD_GENERATOR = server("shield_generator", 40);
	public static final Holder<Attribute> CLEAVE = server("cleave", 10);
	/** 2026-12-13 편집기 반영: 냉기술사 2·천둥 3·사냥꾼 3·약점 타격 6·찌르기·톱날 화살 */
	public static final Holder<Attribute> FREEZE_KILL = server("freeze_kill", 1);
	public static final Holder<Attribute> THUNDER_DAMAGE = server("thunder_damage", 10);
	public static final Holder<Attribute> MOB_XP_BONUS = server("mob_xp_bonus", 10);
	public static final Holder<Attribute> CRIT_OVERFLOW = server("crit_overflow", 10);
	public static final Holder<Attribute> BOW_CRIT_CHANCE = synced("bow_crit_chance", 5);
	public static final Holder<Attribute> CRIT_ARMOR_PIERCE = server("crit_armor_pierce", 30);
	public static final Holder<Attribute> CRIT_BLEED = server("crit_bleed", 60);
	public static final Holder<Attribute> ARROW_CRIT_BLEED = server("arrow_crit_bleed", 60);
	/** 클라이언트가 계산하는 이동 보정(동기화) */
	public static final Holder<Attribute> ACROBAT = synced("acrobat", 1);
	public static final Holder<Attribute> CLIMB_SPEED = synced("climb_speed", 5);
	public static final Holder<Attribute> CROUCH_LEAP = synced("crouch_leap", 5);
	public static final Holder<Attribute> CART_DRIVER = synced("cart_driver", 5);

	// ---- 2026-12-14 편집기 반영(시너지 8종·증강 52종). 값의 뜻은 각 기능 클래스 문서. ----
	// 시간술사(skill/SkillService·TimeWarp)
	public static final Holder<Attribute> COOLDOWN_REDUCTION = server("cooldown_reduction", 0.9);
	public static final Holder<Attribute> COOLDOWN_RESET_CHANCE = server("cooldown_reset_chance", 1);
	public static final Holder<Attribute> TIME_DURATION = server("time_duration", 5);
	public static final Holder<Attribute> TIME_THIEF = server("time_thief", 60);
	public static final Holder<Attribute> EXTRA_ACTIVE_SLOT = server("extra_active_slot", 1);
	// 공허술사(skill/Voidwalker)
	public static final Holder<Attribute> PEARL_SAFE = server("pearl_safe", 1);
	public static final Holder<Attribute> PEARL_COOLDOWN_CUT = server("pearl_cooldown_cut", 0.9);
	public static final Holder<Attribute> TELEPORT_GUARD = server("teleport_guard", 0.9);
	public static final Holder<Attribute> TELEPORT_WELL = server("teleport_well", 1);
	public static final Holder<Attribute> VOID_STEP = server("void_step", 16);
	public static final Holder<Attribute> BLACK_HOLE_ARROW = server("black_hole_arrow", 1);
	// 혈귀(combat/BloodArts)
	public static final Holder<Attribute> BLEED_LIFESTEAL = server("bleed_lifesteal", 5);
	public static final Holder<Attribute> BLOOD_GROWTH = server("blood_growth", 1);
	public static final Holder<Attribute> BLOOD_SCENT = server("blood_scent", 64);
	public static final Holder<Attribute> BLOOD_FEAST = server("blood_feast", 40);
	public static final Holder<Attribute> SUN_BURN = server("sun_burn", 1);
	// 항해사(wild/Sailor)
	public static final Holder<Attribute> BOAT_SPEED = synced("boat_speed", 5);
	public static final Holder<Attribute> TRIDENT_DAMAGE = server("trident_damage", 10);
	public static final Holder<Attribute> TRIDENT_FLAT = server("trident_flat", 20);
	public static final Holder<Attribute> LOYALTY_SPEED = server("loyalty_speed", 5);
	public static final Holder<Attribute> SHIPWRECK_XP = server("shipwreck_xp", 5);
	public static final Holder<Attribute> DROWN_GUARD = server("drown_guard", 1);
	/** 던진 삼지창 속도 +(항해사 3·5단계, 2026-12-16) */
	public static final Holder<Attribute> TRIDENT_SPEED = server("trident_speed", 5);
	/** 삼지창을 던지기까지 당기는 시간 감소율(삼지창 달인). 클라이언트도 판정하므로 동기화 */
	public static final Holder<Attribute> TRIDENT_CHARGE = synced("trident_charge", 0.9);
	/** 돌아오는 삼지창도 피해(항해사 5단계) */
	public static final Holder<Attribute> TRIDENT_RETURN = server("trident_return", 1);
	/** 포세이돈(2026-12-17): 던진 삼지창에 화살 효과 적용 + 맞힌 대상에게 물 감옥 II(값 = 초) */
	public static final Holder<Attribute> POSEIDON = server("poseidon", 60);
	/** 실전 단조(gear/BattleForging) */
	public static final Holder<Attribute> BATTLE_FORGING = server("battle_forging", 1);
	// 분쇄자(combat/Crusher)
	public static final Holder<Attribute> MACE_DAMAGE = server("mace_damage", 10);
	public static final Holder<Attribute> MACE_RADIUS = server("mace_radius", 5);
	public static final Holder<Attribute> LANDING_SHOCK = server("landing_shock", 1);
	public static final Holder<Attribute> HEAVY_LANDING = server("heavy_landing", 1);
	public static final Holder<Attribute> SUPERHERO_LANDING = server("superhero_landing", 1);
	// 건축가(build/Builder)
	public static final Holder<Attribute> BLOCK_SAVE = server("block_save", 1);
	public static final Holder<Attribute> PILLAR = server("pillar", 1);
	public static final Holder<Attribute> SCAFFOLD_INFINITE = server("scaffold_infinite", 1);
	// 미식가(farm/Gourmet)
	public static final Holder<Attribute> EAT_SPEED = synced("eat_speed", 5);
	public static final Holder<Attribute> FOOD_VARIETY = server("food_variety", 1);
	public static final Holder<Attribute> GOLDEN_APPLE_BOOST = server("golden_apple_boost", 1);
	public static final Holder<Attribute> HONEY_CURE = server("honey_cure", 1);
	public static final Holder<Attribute> STEW_SAFE = server("stew_safe", 1);
	/** 양봉업자: 1분마다 꿀병 이 수만큼(augment/MiscPassives) */
	public static final Holder<Attribute> HONEY_SUPPLY = server("honey_supply", 16);
	public static final Holder<Attribute> BANQUET = server("banquet", 1);
	// 불굴(combat/Survivor)
	public static final Holder<Attribute> DEATH_GUARD = server("death_guard", 1);
	public static final Holder<Attribute> TOUGH_LIFE = server("tough_life", 0.9);
	public static final Holder<Attribute> LAST_STAND = server("last_stand", 1);
	public static final Holder<Attribute> MIRACLE = server("miracle", 1);
	// 천둥·성직자·음악가
	public static final Holder<Attribute> LIGHTNING_ROD = server("lightning_rod", 60);
	public static final Holder<Attribute> CHAIN_LIGHTNING = server("chain_lightning", 2);
	public static final Holder<Attribute> PRAYER = server("prayer", 20);
	public static final Holder<Attribute> MUSICIAN_ATTACK_SPEED = server("musician_attack_speed", 2);
	public static final Holder<Attribute> REQUIEM = server("requiem", 20);
	// 소환사·조련사·기술자·사냥꾼
	public static final Holder<Attribute> UNDEAD_LEGION = server("undead_legion", 1);
	public static final Holder<Attribute> WOLF_PACK = server("wolf_pack", 10);
	public static final Holder<Attribute> DRONE = server("drone", 1);
	public static final Holder<Attribute> TROPHY_HUNT = server("trophy_hunt", 1);
	// 방랑자·신비·도박꾼
	public static final Holder<Attribute> VAGABOND = synced("vagabond", 1);
	public static final Holder<Attribute> TAROT = server("tarot", 1);
	public static final Holder<Attribute> REROLL_REFUND = server("reroll_refund", 1);
	// 배틀로얄 전용
	public static final Holder<Attribute> CAMOUFLAGE = server("camouflage", 1);
	public static final Holder<Attribute> SUPPLY_DROP = server("supply_drop", 1);
	public static final Holder<Attribute> BOUNTY_HUNTER = server("bounty_hunter", 1);
	// 2026-12-14 배틀로얄 전용 증강·시너지
	/** 자기장 축소마다 황금 당근 이 수만큼(전투 식량) */
	public static final Holder<Attribute> BR_SHRINK_FOOD = server("br_shrink_food", 64);
	/** 자기장 밖 피해 감소율(자기장 산책자) */
	public static final Holder<Attribute> BR_BORDER_RESIST = server("br_border_resist", 0.9);
	/** 다음 보급 위치를 30초 전에 미리 알림 + 보급 첫 개봉 조각 이 수만큼 추가(떠돌이의 감) */
	public static final Holder<Attribute> BR_SUPPLY_HINT = server("br_supply_hint", 64);
	/** 처치 시 빼앗는 조각 비율 추가(암시장 상인) */
	public static final Holder<Attribute> BR_STEAL_BONUS = server("br_steal_bonus", 1);
	/** 플레이어 처치 시 조각 추가(사냥꾼 4단계 배틀로얄) */
	public static final Holder<Attribute> BR_KILL_FRAGMENTS = server("br_kill_fragments", 64);
	// 2026-12-16 배틀로얄 전용 방어 증강(combat/Guards)
	public static final Holder<Attribute> MELEE_RESIST = server("melee_resist", 0.9);
	public static final Holder<Attribute> CRIT_RESIST = server("crit_resist", 0.9);
	public static final Holder<Attribute> DOT_RESIST = server("dot_resist", 0.9);
	public static final Holder<Attribute> AUGMENT_RESIST = server("augment_resist", 0.9);
	public static final Holder<Attribute> ALL_RESIST = server("all_resist", 0.9);
	/** 한 번에 받는 피해 상한(최대 체력 비율, 0 = 없음) */
	public static final Holder<Attribute> DAMAGE_CAP = server("damage_cap", 1);
	/** 먹거나 마시는 동안 받는 피해 감소 */
	public static final Holder<Attribute> USE_GUARD = server("use_guard", 0.9);
	public static final Holder<Attribute> ENTRENCHED = server("entrenched", 0.9);
	public static final Holder<Attribute> OUTNUMBERED = server("outnumbered", 1);
	public static final Holder<Attribute> EYES_BEHIND = server("eyes_behind", 0.9);
	public static final Holder<Attribute> BURST_GUARD = server("burst_guard", 1);
	public static final Holder<Attribute> ADAPTIVE_ARMOR = server("adaptive_armor", 0.2);
	public static final Holder<Attribute> PAIN_SPLIT = server("pain_split", 0.9);
	public static final Holder<Attribute> OVERHEAL = server("overheal", 1);
	/** 최대 구슬 수 */
	public static final Holder<Attribute> GUARDIAN_ORBS = server("guardian_orbs", 8);
	/** 최대 장갑판 수 */
	public static final Holder<Attribute> ARMOR_PLATES = server("armor_plates", 8);
	public static final Holder<Attribute> SHIELD_TRAINING = server("shield_training", 1);
	public static final Holder<Attribute> SHIELD_PARRY = server("shield_parry", 1);
	/** 막은 피해 반사 비율(0보다 크면 모든 방향 방어·방패 파괴와 무력화 없음) */
	public static final Holder<Attribute> PERFECT_GUARD = server("perfect_guard", 1);
	/** 팀원 피해 중 대신 받는 비율 */
	public static final Holder<Attribute> GUARDIAN_CHAIN = server("guardian_chain", 0.9);
	public static final Holder<Attribute> LAST_BASTION = server("last_bastion", 0.9);
	public static final Holder<Attribute> POCKET_TOTEM = server("pocket_totem", 1);
	/** 축소마다 착용 방어구 내구도 회복 비율 */
	public static final Holder<Attribute> FIELD_REPAIR = server("field_repair", 1);
	/** 축소마다 30초 흡수 체력 */
	public static final Holder<Attribute> ZONE_ABSORB = server("zone_absorb", 40);
	/** 와 샌즈!: 피해·상태 효과 99% 고정 회피 */
	public static final Holder<Attribute> SANS = server("sans", 1);

	private ModAttributes() {
	}

	private static Holder<Attribute> server(String name, double max) {
		return register(name, new RangedAttribute("attribute.name.mayhem." + name, 0.0, 0.0, max));
	}

	private static Holder<Attribute> withDefault(String name, double base, double max) {
		return register(name, new RangedAttribute("attribute.name.mayhem." + name, base, 0.0, max));
	}

	/** 치명타 확률·피해는 H 메뉴 능력치 칸이 보여 주므로 동기화한다(2026-12-13) */
	private static Holder<Attribute> syncedDefault(String name, double base, double max) {
		return register(name, new RangedAttribute("attribute.name.mayhem." + name, base, 0.0, max).setSyncable(true));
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
