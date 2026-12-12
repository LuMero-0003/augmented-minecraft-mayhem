package com.mayhem.client;

import com.mayhem.network.AugmentRosterPayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

/**
 * 증강·시너지 설명 문구. 증강 설명은 {@code augment.<ns>.<id>.desc}(줄바꿈 \n), 배틀로얄 추가 효과는
 * {@code .desc.br}(배틀로얄 모드에서만 표시). 시너지 단계는 {@code synergy.<ns>.<id>.step.<i>}.
 */
public final class AugmentText {
	/** 불이익 시너지(치트): 카드 태그·현황에서 붉게 표시 */
	public static final java.util.Set<String> PENALTY_SYNERGIES = java.util.Set.of("cheat");
	public static final int PENALTY = 0xFFFF5A5A;
	public static final String PENALTY_MARK = "mayhem:penalty";

	public static boolean isPenaltySynergy(net.minecraft.network.chat.Component tag) {
		return PENALTY_MARK.equals(tag.getStyle().getInsertion());
	}

	/** 전용 시너지(기획 메모 "전용 시너지", 2026-12-13): 카드 태그·현황에서 연보라, 현황 맨 위 */
	public static final java.util.Set<String> EXCLUSIVE_SYNERGIES = java.util.Set.of("fisher");
	public static final int EXCLUSIVE = 0xFFD9B8FF;
	public static final String EXCLUSIVE_MARK = "mayhem:exclusive";

	public static boolean isExclusiveSynergy(net.minecraft.network.chat.Component tag) {
		return EXCLUSIVE_MARK.equals(tag.getStyle().getInsertion());
	}

	public static final int DESC = 0xFFE0E0E0;
	public static final int BR_BONUS = 0xFFFF7A5C;
	/** 시너지 색(현황 화면 제목·활성 시너지와 같은 초록) */
	public static final int STEP_ACTIVE = 0xFF8FD18F;
	public static final int STEP_INACTIVE = 0xFF7A7A7A;

	private AugmentText() {
	}

	public static String key(Identifier id) {
		return "augment." + id.getNamespace() + "." + id.getPath();
	}

	/** 설명 줄 목록(색 포함). */
	public static List<Component> descriptionLines(Identifier id, boolean battleRoyale) {
		List<Component> lines = new ArrayList<>();
		for (String line : Component.translatable(key(id) + ".desc").getString().split("\n")) {
			lines.add(Component.literal(line).withColor(DESC));
		}
		String br = key(id) + ".desc.br";
		if (battleRoyale && Language.getInstance().has(br)) {
			lines.add(Component.translatable("mayhem.augment.br_bonus", Component.translatable(br)).withColor(BR_BONUS));
		}
		return lines;
	}

	/** 줄바꿈으로 이은 설명(카드·버튼 툴팁용). */
	public static Component description(Identifier id, boolean battleRoyale) {
		MutableComponent all = Component.empty();
		List<Component> lines = descriptionLines(id, battleRoyale);
		for (int i = 0; i < lines.size(); i++) {
			if (i > 0) {
				all.append("\n");
			}
			all.append(lines.get(i));
		}
		return all;
	}

	/** 시너지 단계 줄: 켜진 단계 초록, 꺼진 단계 회색. 현재 모드에서 켜질 수 없는 모드 전용 단계는 뺀다. */
	public static List<Component> synergyLines(AugmentRosterPayload.Synergy synergy, boolean battleRoyale) {
		Identifier id = synergy.synergy();
		List<Component> lines = new ArrayList<>();
		for (int i = 0; i < synergy.steps().size(); i++) {
			AugmentRosterPayload.Step step = synergy.steps().get(i);
			if ((step.mode() == 2 && !battleRoyale) || (step.mode() == 1 && battleRoyale)) {
				continue;
			}
			Component text = Component.translatableWithFallback(
					"synergy." + id.getNamespace() + "." + id.getPath() + ".step." + i, "");
			lines.add(Component.translatable("mayhem.synergy.step", step.count(), text)
					.withColor(step.active() ? STEP_ACTIVE : STEP_INACTIVE));
		}
		return lines;
	}
}
