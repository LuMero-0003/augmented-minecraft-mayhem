#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// 버프·상태 연출: 화면 가장자리를 색으로 물들이고 맥박처럼 숨쉰다(광폭화·연쇄 처치·흡혈·기사회생).
// Intensity(0~1)는 키프레임 JSON으로 바뀌고, 맥동은 GameTime으로 연속적으로 움직인다. 번쩍임 없음.
uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform SkillVignetteConfig {
    vec3 TintColor;
    float Strength;
    float Intensity;
    float PulseSpeed;
};

layout(location = 0) out vec4 fragColor;

void main() {
    vec3 scene = texture(InSampler, texCoord).rgb;
    float aspect = ScreenSize.x / max(ScreenSize.y, 1.0);
    vec2 p = (texCoord - vec2(0.5)) * vec2(aspect, 1.0);
    float dist = length(p);

    float k = clamp(Intensity * Strength, 0.0, 1.0);
    // GameTime은 하루(24000 tick) 주기 0~1 → tick 단위로 환산해 맥동
    float pulse = 0.72 + 0.28 * sin(GameTime * 24000.0 * 0.45 * PulseSpeed);
    float edge = smoothstep(0.32, 0.95, dist) * pulse;

    // 가장자리로 갈수록 등급 색, 안쪽은 채도를 살짝 올려 긴장감
    float luma = dot(scene, vec3(0.299, 0.587, 0.114));
    vec3 vivid = mix(vec3(luma), scene, 1.0 + 0.35 * k);
    vec3 color = mix(vivid, TintColor * (0.35 + luma), clamp(edge * k * 0.85, 0.0, 1.0));
    color += TintColor * edge * k * 0.18;
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
