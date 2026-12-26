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

    vec3 localMean = (c * 4.0 + (n + s + w + e) * 2.0 + (nw + ne + sw + se)) / 16.0;
    vec3 detail = c - localMean;

    vec3 minN = min(min(min(n, s), min(w, e)), c);
    vec3 maxN = max(max(max(n, s), max(w, e)), c);
    float contrast = dot(maxN - minN, vec3(0.3333));
    float adaptGain = mix(0.65, 0.25, clamp(contrast * 2.2, 0.0, 1.0));

    vec3 restored = clamp(c + detail * adaptGain, minN * 0.96, min(maxN * 1.04, vec3(1.0)));
    float luma = dot(restored, vec3(0.2126, 0.7152, 0.0722));
    vec3 hdColor = clamp(mix(vec3(luma), restored, 1.08), 0.0, 1.0);
    FragColor = vec4(hdColor, 1.0);
}
