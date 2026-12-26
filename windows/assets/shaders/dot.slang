#version 450

layout(std140, set = 0, binding = 0) uniform UBO {
    mat4 MVP;
} global;

layout(push_constant) uniform Push {
    vec4 SourceSize;
    vec4 OriginalSize;
    vec4 OutputSize;
    uint FrameCount;
    float DOT_GAMMA;
    float DOT_SHINE;
    float DOT_CONTRAST;
} params;

#pragma parameter DOT_GAMMA "Dot Gamma" 2.4 1.0 4.0 0.05
#pragma parameter DOT_SHINE "Dot Shine" 0.05 0.0 0.3 0.01
#pragma parameter DOT_CONTRAST "Dot Contrast" 1.0 0.5 1.5 0.05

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

float dotDist(vec2 coord, vec2 srcOff) {
    vec2 d = coord - srcOff;
    return sqrt(dot(d, d));
}

float dotBloom(vec3 col) {
    float bright = dot(col, vec3(0.30, 0.59, 0.11));
    return mix(1.0 + params.DOT_SHINE, 1.0 - params.DOT_SHINE, bright);
}

vec3 dotLookup(vec2 off, vec2 px) {
    vec2 coord = (floor(px + off) + vec2(0.5)) * params.SourceSize.zw;
    vec3 col = texture(Source, coord).rgb;
    float d = dotDist(fract(px), off + vec2(0.5));
    return col * exp(-params.DOT_GAMMA * d * d * dotBloom(col));
}

void main() {
    vec2 px = vTexCoord * params.SourceSize.xy;
    vec3 mid = dotLookup(vec2(0.0, 0.0), px);
    vec3 r = dotLookup(vec2(1.0, 0.0), px);
    vec3 l = dotLookup(vec2(-1.0, 0.0), px);
    vec3 u = dotLookup(vec2(0.0, -1.0), px);
    vec3 d = dotLookup(vec2(0.0, 1.0), px);
    vec3 res = (mid + 0.18 * (r + l + u + d)) * params.DOT_CONTRAST;
    vec2 grid = abs(fract(px) - 0.5) * 2.0;
    float dotMask = mix(0.84, 1.04, smoothstep(0.95, 0.45, max(grid.x, grid.y)));
    FragColor = vec4(clamp(res * dotMask, 0.0, 1.0), 1.0);
}
