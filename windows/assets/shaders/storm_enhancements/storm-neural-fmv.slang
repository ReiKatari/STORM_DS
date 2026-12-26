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
    return dot(c, vec3(0.299, 0.587, 0.114));
}

void main() {
    vec2 texel = params.SourceSize.zw;
    vec3 c  = texture(Source, vTexCoord).rgb;
    float lc = luma(c);

    vec3 acc = c * 1.5;
    float wTotal = 1.5;
    vec2 offsets[8] = vec2[8](
        vec2(-1.0,  0.0), vec2( 1.0,  0.0),
        vec2( 0.0, -1.0), vec2( 0.0,  1.0),
        vec2(-1.0, -1.0), vec2( 1.0, -1.0),
        vec2(-1.0,  1.0), vec2( 1.0,  1.0)
    );
    for (int i = 0; i < 8; i++) {
        vec3 s = texture(Source, clamp(vTexCoord + offsets[i] * texel, vec2(0.001), vec2(0.999))).rgb;
        float diff = abs(luma(s) - lc);
        float w = exp(-diff * diff * 65.0) * (i < 4 ? 0.85 : 0.55);
        acc += s * w;
        wTotal += w;
    }
    vec3 denoised = acc / wTotal;

    vec3 blurWide = (
        texture(Source, vTexCoord + vec2(-2.0, 0.0) * texel).rgb +
        texture(Source, vTexCoord + vec2( 2.0, 0.0) * texel).rgb +
        texture(Source, vTexCoord + vec2(0.0, -2.0) * texel).rgb +
        texture(Source, vTexCoord + vec2(0.0,  2.0) * texel).rgb
    ) * 0.25;
    vec3 deblocked = mix(denoised, blurWide, 0.12 * (1.0 - clamp(abs(lc - luma(blurWide)) * 12.0, 0.0, 1.0)));
    vec3 finalCol = clamp(deblocked + (c - denoised) * 0.22, 0.0, 1.0);
    FragColor = vec4(finalCol, 1.0);
}
