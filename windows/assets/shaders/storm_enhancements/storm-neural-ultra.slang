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
    vec3 c  = texture(Source, vTexCoord).rgb;
    vec3 n  = texture(Source, vTexCoord + vec2(0.0, -texel.y)).rgb;
    vec3 s  = texture(Source, vTexCoord + vec2(0.0,  texel.y)).rgb;
    vec3 w  = texture(Source, vTexCoord + vec2(-texel.x, 0.0)).rgb;
    vec3 e  = texture(Source, vTexCoord + vec2( texel.x, 0.0)).rgb;
    vec3 nw = texture(Source, vTexCoord + vec2(-texel.x, -texel.y)).rgb;
    vec3 ne = texture(Source, vTexCoord + vec2( texel.x, -texel.y)).rgb;
    vec3 sw = texture(Source, vTexCoord + vec2(-texel.x,  texel.y)).rgb;
    vec3 se = texture(Source, vTexCoord + vec2( texel.x,  texel.y)).rgb;

    float lc = luma(c);
    float wn = exp(-abs(luma(n) - lc) * 14.0);
    float ws = exp(-abs(luma(s) - lc) * 14.0);
    float ww = exp(-abs(luma(w) - lc) * 14.0);
    float we = exp(-abs(luma(e) - lc) * 14.0);
    float wSum = 1.0 + wn + ws + ww + we;
    vec3 bilateral = (c + n * wn + s * ws + w * ww + e * we) / wSum;

    float gx = (luma(ne) + 2.0 * luma(e) + luma(se)) - (luma(nw) + 2.0 * luma(w) + luma(sw));
    float gy = (luma(sw) + 2.0 * luma(s) + luma(se)) - (luma(nw) + 2.0 * luma(n) + luma(ne));
    float edgeMag = clamp(length(vec2(gx, gy)) * 1.35, 0.0, 1.0);

    vec3 ring = (n + s + w + e) * 0.25;
    vec3 sharpened = clamp(bilateral + (c - ring) * (0.48 * edgeMag), 0.0, 1.0);
    vec3 minN = min(min(min(n, s), min(w, e)), c);
    vec3 maxN = max(max(max(n, s), max(w, e)), c);
    vec3 outCol = clamp(mix(bilateral, sharpened, edgeMag), minN, maxN);
    FragColor = vec4(outCol, 1.0);
}
