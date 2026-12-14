package com.mayhem.client.fx;

import com.mayhem.augment.AugmentTier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/**
 * UI 효과음. 지금은 바닐라 소리를 음높이·조합으로 재사용한다(전용 .ogg가 생기면 여기만 바꾼다).
 * 모두 UI(마스터) 채널, 클라이언트에서만 재생한다.
 */
public final class MayhemSounds {
	private MayhemSounds() {
	}

	private static void play(Holder<SoundEvent> sound, float pitch, float volume) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
	}

	private static void play(SoundEvent sound, float pitch, float volume) {
		play(Holder.direct(sound), pitch, volume);
	}

	/** 시작 효과 슬롯이 한 칸 넘어갈 때: 느려질수록 음이 올라간다. */
	public static void startEffectTick(float progress) {
		play(SoundEvents.NOTE_BLOCK_HAT, 1.4F + 0.6F * progress, 0.6F);
	}

	/** 시작 효과 확정 */
	/** 몬스터 진영 뽑기 확정: 낮은 울림 */
	public static void monsterDraft() {
		play(SoundEvents.NOTE_BLOCK_BASS, 0.5F, 0.9F);
		play(SoundEvents.AMETHYST_BLOCK_CHIME, 0.6F, 0.8F);
	}

	public static void startEffectReveal() {
		play(SoundEvents.PLAYER_LEVELUP, 1.2F, 0.8F);
		play(SoundEvents.BEACON_ACTIVATE, 1.5F, 0.7F);
	}

	/** 증강 후보 등장: 등급이 높을수록 웅장하게. */
	public static void reveal(AugmentTier tier) {
		switch (tier) {
			case IRON -> play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1F);
			case GOLD -> {
				play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 1F);
				play(SoundEvents.NOTE_BLOCK_CHIME, 1.5F, 0.6F);
			}
			case DIAMOND -> {
				play(SoundEvents.BEACON_ACTIVATE, 1.6F, 0.7F);
				play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.5F, 1F);
			}
			case NETHERITE -> {
				play(SoundEvents.BEACON_ACTIVATE, 0.9F, 0.8F);
				play(SoundEvents.TRIAL_SPAWNER_OMINOUS_ACTIVATE, 1.2F, 0.6F);
			}
			case EMERALD -> {
				play(SoundEvents.BEACON_ACTIVATE, 1.2F, 0.8F);
				play(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.4F, 1F);
			}
		}
	}

	public static void pick() {
		play(SoundEvents.PLAYER_LEVELUP, 1.6F, 0.5F);
		play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 1F);
	}

	public static void reroll() {
		play(SoundEvents.UI_LOOM_SELECT_PATTERN, 1.3F, 1F);
		play(SoundEvents.BOOK_PAGE_TURN, 1.1F, 1F);
	}

	public static void forfeit() {
		play(SoundEvents.AMETHYST_BLOCK_CHIME, 0.7F, 1F);
	}

	public static void buy() {
		play(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F, 0.6F);
		play(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 1.2F, 0.8F);
	}

	/** 증강 선택권 획득(레벨업·상점 등). */
	public static void tokenGained() {
		play(SoundEvents.PLAYER_LEVELUP, 1.4F, 0.4F);
		play(SoundEvents.NOTE_BLOCK_CHIME, 1.8F, 0.7F);
	}

	public static void fragmentGained() {
		play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.6F, 0.8F);
	}

	/** 액티브 보관함: 장착·해제·선택 */
	public static void equip() {
		play(SoundEvents.ARMOR_EQUIP_GENERIC, 1.2F, 0.7F);
	}

	public static void select() {
		play(SoundEvents.UI_BUTTON_CLICK, 1.4F, 0.4F);
	}

	public static void denied() {
		play(com.mayhem.skill.ModSounds.UI_SKILL_DENIED, 1F, 0.8F);
	}

	public static void cooldownReady() {
		play(com.mayhem.skill.ModSounds.UI_COOLDOWN_READY, 1F, 0.7F);
	}
}
