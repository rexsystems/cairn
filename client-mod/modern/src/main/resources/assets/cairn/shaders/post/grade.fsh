#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D HistorySampler;
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 result;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
    vec2 HistorySize;
};
layout(std140) uniform ColorSettings {
    vec4 Curve;
    float Persistence;
};

void main() {
    vec3 rgb = texture(InSampler, texCoord).rgb;
    float luma = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
    vec3 axis = vec3(0.577350269);
    float angle = radians(Curve.w);
    vec3 rotated = rgb * cos(angle) + cross(axis, rgb) * sin(angle)
                 + axis * dot(axis, rgb) * (1.0 - cos(angle));
    vec3 graded = mix(vec3(luma), rotated, Curve.x);
    graded = clamp(((graded - 0.5) * Curve.z + 0.5) * Curve.y, 0.0, 1.0);
    vec4 previous = texture(HistorySampler, texCoord);
    result = vec4(mix(graded, previous.rgb, Persistence * step(0.5, previous.a)), 1.0);
}
