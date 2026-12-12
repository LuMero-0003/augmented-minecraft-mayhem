# 효과음 보관함

아직 게임에 연결하지 않은 전용 효과음. 쓸 곳이 생기면 `mod/src/main/resources/assets/mayhem/sounds/ai/<분류>/<이름>.ogg`로 옮기고
`sounds.json`의 해당 이벤트를 `"mayhem:ai/<분류>/<이름>"`으로 바꾼다. 여기 있는 파일은 JAR에 들어가지 않는다.

모두 `mod/tools/gen_sounds_ai.py`(Stable Audio Open, 로컬 GPU)로 만들었다. 모노, 앞뒤 무음 제거.

| 파일 | 용도(사용자 의견, 2026-12-12) | 원래 후보 |
|---|---|---|
| `blade_clash_1.ogg` | 검이 튕기는 소리 | `skill/spin_hit` c4 (칼날 절삭) |
| `blade_clash_2.ogg` | 검이 튕기는 소리 | `skill/spin_hit_c` c3 (MMO 근접 타격) |
| `blade_clash_3.ogg` | 검이 튕기는 소리 | `skill/spin_hit_c` c4 (MMO 근접 타격) |
| `blunt_hit_1.ogg` | 묵직한 타격: 주먹·둔기로 때리는 소리 | `skill/spin_hit_d` c1 (MMO 묵직한 베기) |