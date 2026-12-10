#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// 증강 등장 연출: 화면 중앙에서 등급 색 고리가 퍼지고, 가장자리 틴트·빛줄기가 함께 사라진다. 번쩍임 없음.
// - Progress(0~1)는 JSON 고정값이다. 시간 진행은 키프레임 JSON(augment_reveal/<tier>_<level>_fN)을 tick마다 바꿔서 만든다.
// - 빛줄기 회전처럼 연속적인 움직임은 Globals.GameTime을 쓴다(시작 시각과 무관한 반복 움직임에만 사용).
// - Strength가 0이면 원본 화면과 같다.
uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform AugmentRevealConfig {
    vec3 TintColor;
    float Strength;
    float Progress;
};

layout(location = 0) out vec4 fragColor;

void main() {
    vec3 scene = texture(InSampler, texCoord).rgb;
    float aspect = ScreenSize.x / max(ScreenSize.y, 1.0);
    vec2 p = (texCoord - vec2(0.5)) * vec2(aspect, 1.0);
    float dist = length(p);

    float t = clamp(Progress, 0.0, 1.0);
    float fade = 1.0 - t;
    float eased = 1.0 - pow(1.0 - t, 3.0);

    // 퍼지는 고리
    float radius = eased * 1.1;
    float ring = exp(-pow((dist - radius) / 0.06, 2.0)) * fade;

    // 가장자리 틴트(처음에 강하고 점점 사라짐)
    float edge = smoothstep(0.35, 0.95, dist) * (0.35 + 0.65 * fade);

    // 중앙에서 도는 은은한 빛줄기
    float angle = atan(p.y, p.x);
    float rays = pow(abs(sin(angle * 6.0 + GameTime * 1200.0)), 12.0) * smoothstep(0.9, 0.0, dist) * fade * 0.6;

    float glow = clamp((ring * 0.9 + rays) * Strength, 0.0, 0.35);
    vec3 color = mix(scene, TintColor, clamp(edge * Strength * 0.6, 0.0, 1.0));
    color += TintColor * glow;
    fragColor = vec4(min(color, vec3(1.0)), 1.0);
}
