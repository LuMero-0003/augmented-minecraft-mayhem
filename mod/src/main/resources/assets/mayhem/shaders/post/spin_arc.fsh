#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// 회전 베기 연출: 화면 가장자리를 한 바퀴 도는 칼날 궤적. 궤적 뒤쪽으로 회전 방향 모션 블러와 은빛 틴트가 남는다.
// Progress 0→1에 한 바퀴. 밝기를 크게 올리지 않는다(번쩍임 없음).
uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform SpinArcConfig {
    vec3 TintColor;
    float Strength;
    float Progress;
};

layout(location = 0) out vec4 fragColor;

void main() {
    float aspect = ScreenSize.x / max(ScreenSize.y, 1.0);
    vec2 p = (texCoord - vec2(0.5)) * vec2(aspect, 1.0);
    float dist = length(p);
    float t = clamp(Progress, 0.0, 1.0);

    float angle = atan(p.y, p.x);
    float head = t * 6.2831853 * 1.1 - 1.5707963;
    float behind = mod(head - angle + 12.5663706, 6.2831853);
    float trail = exp(-behind * 1.4) * (1.0 - smoothstep(0.7, 1.0, t));
    float band = smoothstep(0.15, 0.5, dist);
    float k = clamp(trail * band * Strength, 0.0, 1.0);

    vec3 scene = texture(InSampler, texCoord).rgb;
    vec3 blur = vec3(0.0);
    for (int i = 0; i < 6; i++) {
        float r = -0.05 * k * float(i);
        vec2 q = vec2(p.x * cos(r) - p.y * sin(r), p.x * sin(r) + p.y * cos(r));
        blur += texture(InSampler, q / vec2(aspect, 1.0) + vec2(0.5)).rgb;
    }
    blur /= 6.0;
    vec3 color = mix(scene, blur, clamp(k * 1.6, 0.0, 1.0));
    float luma = dot(color, vec3(0.299, 0.587, 0.114));
    float edgeLine = exp(-pow(behind / 0.08, 2.0)) * band * Strength * (1.0 - t);
    color = mix(color, TintColor * max(luma, 0.4), clamp(k * 0.4 + edgeLine * 0.5, 0.0, 1.0));
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
