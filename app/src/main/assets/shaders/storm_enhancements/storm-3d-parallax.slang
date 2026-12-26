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

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

void main() {
    vec2 texel = params.SourceSize.zw;
    vec2 cu = clamp(vTexCoord, vec2(0.001), vec2(0.999));
    vec3 center = texture(Source, cu).rgb;
    float lum = luma(center);
    float lumL = luma(texture(Source, clamp(cu - vec2(texel.x * 2.0, 0.0), vec2(0.001), vec2(0.999))).rgb);
    float lumR = luma(texture(Source, clamp(cu + vec2(texel.x * 2.0, 0.0), vec2(0.001), vec2(0.999))).rgb);
    float relief = clamp((lumR - lumL) * 1.8, -0.35, 0.35);

    float depth = clamp(lum * 0.60 + smoothstep(0.10, 0.95, cu.y) * 0.30 + abs(relief) * 0.25, 0.0, 1.0);
    float sway = sin(float(params.FrameCount) * 0.045) * 0.0045;
    vec2 uvOffset = vec2((depth - 0.45) * sway, 0.0);

    vec3 fg = texture(Source, clamp(cu + uvOffset, vec2(0.001), vec2(0.999))).rgb;
    vec3 bg = texture(Source, clamp(cu - uvOffset * 0.5, vec2(0.001), vec2(0.999))).rgb;
    vec3 depthMix = mix(bg, fg, 0.78);
    vec3 shaded = clamp(depthMix * (1.0 + relief * 0.14), 0.0, 1.0);
    FragColor = vec4(shaded, 1.0);
}
