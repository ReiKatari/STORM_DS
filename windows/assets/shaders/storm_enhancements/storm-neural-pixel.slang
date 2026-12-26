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
    vec2 pos = vTexCoord * params.SourceSize.xy - 0.5;
    vec2 f = fract(pos);
    vec2 base = (floor(pos) + 0.5) * texel;

    vec3 c  = texture(Source, base).rgb;
    vec3 n  = texture(Source, base + vec2(0.0, -texel.y)).rgb;
    vec3 s  = texture(Source, base + vec2(0.0,  texel.y)).rgb;
    vec3 w  = texture(Source, base + vec2(-texel.x, 0.0)).rgb;
    vec3 e  = texture(Source, base + vec2( texel.x, 0.0)).rgb;
    vec3 nw = texture(Source, base + vec2(-texel.x, -texel.y)).rgb;
    vec3 ne = texture(Source, base + vec2( texel.x, -texel.y)).rgb;
    vec3 sw = texture(Source, base + vec2(-texel.x,  texel.y)).rgb;
    vec3 se = texture(Source, base + vec2( texel.x,  texel.y)).rgb;

    float dH = abs(luma(w) - luma(e)) + 0.5 * (abs(luma(nw) - luma(ne)) + abs(luma(sw) - luma(se)));
    float dV = abs(luma(n) - luma(s)) + 0.5 * (abs(luma(nw) - luma(sw)) + abs(luma(ne) - luma(se)));
    float dD1 = abs(luma(nw) - luma(se));
    float dD2 = abs(luma(ne) - luma(sw));

    vec3 lin = texture(Source, vTexCoord).rgb;
    vec2 sharpF = smoothstep(0.18, 0.82, f);
    vec3 sharpSample = mix(
        mix(c, e, sharpF.x),
        mix(s, se, sharpF.x),
        sharpF.y
    );

    float edgeWeight = clamp((dH + dV) * 1.4 - abs(dD1 - dD2) * 0.5, 0.0, 1.0);
    vec3 minN = min(min(min(n, s), min(w, e)), c);
    vec3 maxN = max(max(max(n, s), max(w, e)), c);
    vec3 outCol = clamp(mix(lin, sharpSample, 0.45 + 0.50 * edgeWeight), minN, maxN);
    FragColor = vec4(outCol, 1.0);
}
