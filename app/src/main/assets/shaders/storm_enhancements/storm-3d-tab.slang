#version 450

layout(std140, set = 0, binding = 0) uniform UBO {
    mat4 MVP;
} global;

layout(push_constant) uniform Push {
    vec4 SourceSize;
    vec4 OriginalSize;
    vec4 OutputSize;
    uint FrameCount;
} params;

#pragma stage vertex
layout(location = 0) in vec4 Position;
layout(location = 1) in vec2 TexCoord;
layout(location = 0) out vec2 vTexCoord;

void main() {
    gl_Position = global.MVP * Position;
    vTexCoord = TexCoord;
}

#pragma stage fragment
layout(location = 0) in vec2 vTexCoord;
layout(location = 0) out vec4 FragColor;
layout(set = 0, binding = 2) uniform sampler2D Source;

float estimateDepth(vec2 uv) {
    vec3 c = texture(Source, uv).rgb;
    float lum = dot(c, vec3(0.2126, 0.7152, 0.0722));
    return clamp(lum * 0.65 + smoothstep(0.15, 0.95, uv.y) * 0.35, 0.0, 1.0);
}

void main() {
    bool isBottom = vTexCoord.y >= 0.5;
    vec2 eyeUV = vec2(vTexCoord.x, isBottom ? (vTexCoord.y - 0.5) * 2.0 : vTexCoord.y * 2.0);
    float depth = estimateDepth(eyeUV);
    float shift = (depth - 0.45) * 0.012 * (isBottom ? 1.0 : -1.0);
    vec2 sampleUV = clamp(eyeUV + vec2(shift, 0.0), vec2(0.0), vec2(1.0));
    FragColor = vec4(texture(Source, sampleUV).rgb, 1.0);
}
