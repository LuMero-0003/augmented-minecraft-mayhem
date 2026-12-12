#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// 브레스 연출: 화면 아래·가장자리가 열기처럼 일렁이고 보랏빛으로 물든다. 일렁임은 GameTime으로 계속 움직인다.
// Intensity(0~1)는 키프레임 JSON으로 바뀐다. 번쩍임 없음.
uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform HeatHazeConfig {
    vec3 TintColor;
    float Strength;
    float Intensity;
    float PulseSpeed;
};

layout(location = 0) out vec4 fragColor;

void main() {
    float aspect = ScreenSize.x / max(ScreenSize.y, 1.0);
    vec2 p = (texCoord - vec2(0.5)) * vec2(aspect, 1.0);
    float dist = length(p);
    float k = clamp(Intensity * Strength, 0.0, 1.0);
    float time = GameTime * 24000.0 * 0.5 * PulseSpeed;

    float mask = 0.35 + 0.65 * smoothstep(0.15, 0.75, dist);
    vec2 wobble = vec2(sin(texCoord.y * 42.0 + time * 3.1) + sin(texCoord.y * 17.0 - time * 1.7),
            cos(texCoord.x * 37.0 + time * 2.6)) * 0.0035 * k * mask;
    vec3 color = texture(InSampler, texCoord + wobble).rgb;

    float vignette = smoothstep(0.3, 0.95, dist) * k;
    float luma = dot(color, vec3(0.299, 0.587, 0.114));
    color = mix(color, TintColor * (0.3 + luma), vignette * 0.7);
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
