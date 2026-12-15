package com.mayhem.skill;

import com.mayhem.Mayhem;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

/**
 * 모드 전용 효과음. 소리 파일은 assets/mayhem/sounds/*.ogg, 매핑은 assets/mayhem/sounds.json.
 * 서버에서 위치 소리로 재생하면 주변 플레이어 모두 듣는다(소리 id만 전송).
 */
public final class ModSounds {
	private static final Map<String, Holder<SoundEvent>> ALL = new LinkedHashMap<>();

	/** 전리품 상자 첫 발견(2026-12-13) */
	public static final Holder<SoundEvent> EVENT_TREASURE = register("event.treasure");
	public static final Holder<SoundEvent> EVENT_ELITE = register("event.elite");
	public static final Holder<SoundEvent> SKILL_DASH = register("skill.dash");
	public static final Holder<SoundEvent> SKILL_SHOCKWAVE = register("skill.shockwave");
	public static final Holder<SoundEvent> SKILL_BERSERK = register("skill.berserk");
	public static final Holder<SoundEvent> SKILL_LIFESTEAL = register("skill.lifesteal");
	public static final Holder<SoundEvent> SKILL_SECOND_WIND = register("skill.second_wind");
	public static final Holder<SoundEvent> SKILL_FRENZY = register("skill.frenzy");
	public static final Holder<SoundEvent> SKILL_TELEPORT = register("skill.teleport");
	public static final Holder<SoundEvent> SKILL_THORNS = register("skill.thorns");
	public static final Holder<SoundEvent> SKILL_FEVER = register("skill.fever");
	public static final Holder<SoundEvent> SKILL_BONUS_DROP = register("skill.bonus_drop");
	public static final Holder<SoundEvent> SKILL_AIR_JUMP = register("skill.air_jump");
	public static final Holder<SoundEvent> SKILL_CRIT = register("skill.crit");
	public static final Holder<SoundEvent> SKILL_DUAL_BLADES = register("skill.dual_blades");
	public static final Holder<SoundEvent> SKILL_DODGE = register("skill.dodge");
	public static final Holder<SoundEvent> SKILL_BREATH = register("skill.breath");
	public static final Holder<SoundEvent> SKILL_BREATH_LOOP = register("skill.breath_loop");
	public static final Holder<SoundEvent> SKILL_SPIN_SLASH = register("skill.spin_slash");
	public static final Holder<SoundEvent> SKILL_SPIN_HIT = register("skill.spin_hit");
	public static final Holder<SoundEvent> SKILL_AXE_HIT = register("skill.axe_hit");
	public static final Holder<SoundEvent> SKILL_PHOENIX = register("skill.phoenix");
	public static final Holder<SoundEvent> SKILL_INK = register("skill.ink");
	public static final Holder<SoundEvent> SKILL_BODY_SLAM = register("skill.body_slam");
	public static final Holder<SoundEvent> SKILL_FIRE_ZONE = register("skill.fire_zone");
	// 2026-12-13: 새 스킬(전부 바닐라 이벤트를 가리킨다)
	public static final Holder<SoundEvent> SKILL_FROST = register("skill.frost");
	public static final Holder<SoundEvent> SKILL_BLIZZARD = register("skill.blizzard");
	public static final Holder<SoundEvent> SKILL_BLIZZARD_BED = register("skill.blizzard_bed");
	public static final Holder<SoundEvent> SKILL_SONIC_BLAST = register("skill.sonic_blast");
	public static final Holder<SoundEvent> SKILL_WAR_DRUM = register("skill.war_drum");
	public static final Holder<SoundEvent> SKILL_HEAL_BELL = register("skill.heal_bell");
	public static final Holder<SoundEvent> SKILL_SMOKE_BOMB = register("skill.smoke_bomb");
	public static final Holder<SoundEvent> SKILL_METEOR = register("skill.meteor");
	public static final Holder<SoundEvent> SKILL_TRAP = register("skill.trap");
	public static final Holder<SoundEvent> SKILL_TURRET = register("skill.turret");
	public static final Holder<SoundEvent> SKILL_GRAPPLE = register("skill.grapple");
	public static final Holder<SoundEvent> SKILL_REWIND = register("skill.rewind");
	public static final Holder<SoundEvent> SKILL_STORM = register("skill.storm");
	public static final Holder<SoundEvent> SKILL_STATIC = register("skill.static");
	public static final Holder<SoundEvent> SKILL_DIVINE = register("skill.divine");
	public static final Holder<SoundEvent> SKILL_TRADER = register("skill.trader");
	public static final Holder<SoundEvent> SKILL_TNT_TOSS = register("skill.tnt_toss");
	public static final Holder<SoundEvent> SKILL_FLAME_DASH = register("skill.flame_dash");
	public static final Holder<SoundEvent> SKILL_SUMMON = register("skill.summon");
	public static final Holder<SoundEvent> SKILL_LYRE = register("skill.lyre");
	public static final Holder<SoundEvent> UI_COOLDOWN_READY = register("ui.cooldown_ready");
	public static final Holder<SoundEvent> UI_SKILL_DENIED = register("ui.skill_denied");
	// 2026-12-13 시너지 없는 증강(임시: 바닐라 이벤트)
	public static final Holder<SoundEvent> SKILL_SIXTH_SENSE = register("skill.sixth_sense");
	public static final Holder<SoundEvent> SKILL_SHIELD_CHARGE = register("skill.shield_charge");
	public static final Holder<SoundEvent> SKILL_SHIELD_COUNTER = register("skill.shield_counter");
	public static final Holder<SoundEvent> SKILL_CLEAVE = register("skill.cleave");
	public static final Holder<SoundEvent> SKILL_SOUL_ABSORB = register("skill.soul_absorb");
	public static final Holder<SoundEvent> SKILL_GRAVITY_WELL = register("skill.gravity_well");
	public static final Holder<SoundEvent> SKILL_SANDEVISTAN_END = register("skill.sandevistan_end");
	public static final Holder<SoundEvent> SKILL_GRAVITY_PULL = register("skill.gravity_pull");
	public static final Holder<SoundEvent> SKILL_GRAVITY_HIT = register("skill.gravity_hit");
	public static final Holder<SoundEvent> SKILL_TIME_SLOW = register("skill.time_slow");
	public static final Holder<SoundEvent> SKILL_SANDEVISTAN = register("skill.sandevistan");
	public static final Holder<SoundEvent> SKILL_TIME_END = register("skill.time_end");
	// 2026-12-14 편집기 반영분(바닐라 소리 매핑)
	public static final Holder<SoundEvent> SKILL_EARTHQUAKE = register("skill.earthquake");
	public static final Holder<SoundEvent> SKILL_TIDAL_WAVE = register("skill.tidal_wave");
	public static final Holder<SoundEvent> SKILL_TIDAL_WAVE_LOOP = register("skill.tidal_wave_loop");
	public static final Holder<SoundEvent> SKILL_TIME_STOP = register("skill.time_stop");
	public static final Holder<SoundEvent> SKILL_BLOOD_MAGIC = register("skill.blood_magic");
	public static final Holder<SoundEvent> SKILL_BLESSING = register("skill.blessing");
	public static final Holder<SoundEvent> SKILL_THUNDER_GOD = register("skill.thunder_god");
	public static final Holder<SoundEvent> SKILL_BAIT = register("skill.bait");
	public static final Holder<SoundEvent> SKILL_INSTANT_FORT = register("skill.instant_fort");
	public static final Holder<SoundEvent> SKILL_LANDING = register("skill.landing");
	public static final Holder<SoundEvent> SKILL_VOID_STEP = register("skill.void_step");
	public static final Holder<SoundEvent> SKILL_LAST_STAND = register("skill.last_stand");
	public static final Holder<SoundEvent> SKILL_MIRACLE = register("skill.miracle");
	public static final Holder<SoundEvent> SKILL_SUPPLY_DROP = register("skill.supply_drop");

	// 2026-12-16 배틀로얄 전용 방어 증강(바닐라 소리를 가리킴)
	public static final Holder<SoundEvent> SKILL_BARRIER = register("skill.barrier");
	public static final Holder<SoundEvent> SKILL_IRON_WILL = register("skill.iron_will");
	public static final Holder<SoundEvent> SKILL_BLADE_WARD = register("skill.blade_ward");
	public static final Holder<SoundEvent> SKILL_DEFLECT = register("skill.deflect");
	public static final Holder<SoundEvent> SKILL_PARRY = register("skill.parry");
	public static final Holder<SoundEvent> SKILL_ORB_BLOCK = register("skill.orb_block");
	public static final Holder<SoundEvent> SKILL_PLATE_BREAK = register("skill.plate_break");
	public static final Holder<SoundEvent> SKILL_FIELD_REPAIR = register("skill.field_repair");
	public static final Holder<SoundEvent> SKILL_COVER = register("skill.cover");
	public static final Holder<SoundEvent> SKILL_DECOY = register("skill.decoy");
	public static final Holder<SoundEvent> SKILL_BRAMBLE = register("skill.bramble");
	public static final Holder<SoundEvent> SKILL_ICE_SHELL = register("skill.ice_shell");
	public static final Holder<SoundEvent> SKILL_ICE_BREAK = register("skill.ice_break");
	public static final Holder<SoundEvent> SKILL_PHASE = register("skill.phase");
	public static final Holder<SoundEvent> SKILL_DOME = register("skill.dome");
	public static final Holder<SoundEvent> SKILL_KARMA = register("skill.karma");
	public static final Holder<SoundEvent> SKILL_KARMA_RELEASE = register("skill.karma_release");

	private ModSounds() {
	}

	private static Holder<SoundEvent> register(String path) {
		var id = Mayhem.id(path);
		Holder<SoundEvent> holder = Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, id,
				SoundEvent.createVariableRangeEvent(id));
		ALL.put(path, holder);
		return holder;
	}

	public static Map<String, Holder<SoundEvent>> all() {
		return ALL;
	}

	/** 클래스 로딩으로 등록을 확정한다(엔트리포인트에서 호출). */
	public static void init() {
	}
}
