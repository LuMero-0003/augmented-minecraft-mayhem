# PostEffect 노하우 (Minecraft 26.4)

증강 등장 연출을 만들며 확인한 것. 실제 증강 효과(분노·은신·저체력 등)를 만들 때 이 순서로 판단한다.

## 1. 구조
- 체인 정의: `assets/mayhem/post_effect/<path>.json` → id `mayhem:<path>`(하위 폴더 가능: `augment_reveal/iron_low_f0`).
- 셰이더: `assets/mayhem/shaders/post/<name>.fsh`, JSON에서 `"fragment_shader": "mayhem:post/<name>"`. 정점 셰이더는 바닐라 `minecraft:core/screentriangle`.
- 패스 2개가 기본형: `minecraft:main` → (내 셰이더) → `swap` → `minecraft:post/blit` → `minecraft:main`.
- 적용: `LocalPlayerPostEffectsMixin`이 `getActivePostEffects()` 결과 뒤에 `VisualCueManager.activeEffects()`를 붙인다. 바닐라/서버 `/posteffect` 목록은 건드리지 않으므로 복원 처리가 필요 없다.

## 2. 유니폼
- JSON `uniforms` 블록 = 셰이더의 `layout(std140) uniform <블록이름>`. 이름·타입·순서를 맞춘다(std140 정렬: `vec3` 다음 `float`은 같은 16바이트에 들어간다).
- **값은 로드 시 고정.** `PostPass`는 로드할 때 `GpuDevice.createBuffer`로 고정 버퍼를 만든다. 런타임에 값을 바꾸는 공식 API는 없다.
- 그래서 변하는 값은 두 가지 방법으로 만든다.
  1. **키프레임 JSON 교체**: 진행도·강도별로 JSON을 미리 만들고 tick마다 다른 id를 활성화한다. 단계가 tick(50ms) 단위라 짧은 연출(1초 안팎)에 적합. 파일 수 = 종류 × 강도 × 프레임이므로 **생성기 스크립트**(`mod/tools/gen_post_effects.py`)로 만들고 손으로 고치지 않는다.
  2. **Globals 유니폼**: `#include <minecraft:globals.glsl>`로 `GameTime`(하루 주기 0~1), `ScreenSize`를 읽는다. 시작 시각을 모르므로 회전·물결 같은 반복 움직임에만 쓴다.
- 체력 비율처럼 연속값에 따라 강도가 바뀌는 효과는 강도를 4~5단계로 양자화한 JSON을 두고 단계가 바뀔 때만 교체한다(매 tick 교체 불필요).
- (미시도) 믹스인으로 `PostPass` 버퍼를 갱신하는 방법은 버퍼 사용 플래그(복사 가능 여부) 확인이 필요해 보류. 키프레임으로 부족할 때만 검토한다.

## 3. 접근성 규칙(필수)
- `Strength`가 0이면 원본 화면과 같아야 한다(모든 항에 Strength를 곱한다).
- 밝기 증가는 상한을 둔다(등장 연출은 `glow ≤ 0.35`). 번쩍임(짧은 고휘도 깜빡임) 효과는 별도 차단 옵션과 함께 만든다.
- 설정 `postEffectLevel` OFF면 요청해도 붙이지 않는다. 소리·HUD는 별도로 정보를 전달한다.

## 4. 검증 방법
- JSON·셰이더 오류는 컴파일로 안 잡힌다. `runClientGameTest`에서 적용 id 확인(`gameRenderer.getAppliedPostEffects()`) + 스크린샷(`build/run/clientGameTest/screenshots`)으로 프레임을 본다. 로그에서 `shader`/`post_effect` 오류를 검색한다.
- 시간 연출은 `waitTicks(n)` 후 스크린샷을 여러 장 찍어 프레임별로 확인한다(`reveal_<tier>_early/mid`).

## 5. 현재 구현: 증강 등장(`augment_reveal`)
- 16프레임(0.8초), 1 tick당 1프레임. 중앙에서 등급 색 고리가 퍼지고 가장자리 틴트·회전 빛줄기가 사라진다.
- 등급 색: iron 은백 / gold 금 / diamond 청록 / netherite 보라. 강도 low 0.35 / medium 0.7 / high 1.0.
- 등장 효과음(`MayhemSounds.reveal`)은 연출 설정과 무관하게 재생된다.
