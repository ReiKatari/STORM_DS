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
    vec2 ps = params.SourceSize.zw;
    vec2 px = fract(vTexCoord * params.SourceSize.xy);
    vec2 base = (floor(vTexCoord * params.SourceSize.xy) + 0.5) * ps;
    vec3 c  = texture(Source, base).rgb;
    vec3 n  = texture(Source, base + vec2(0.0, -ps.y)).rgb;
    vec3 s  = texture(Source, base + vec2(0.0,  ps.y)).rgb;
    vec3 w  = texture(Source, base + vec2(-ps.x, 0.0)).rgb;
    vec3 e  = texture(Source, base + vec2( ps.x, 0.0)).rgb;
    vec3 nw = texture(Source, base + vec2(-ps.x, -ps.y)).rgb;
    vec3 ne = texture(Source, base + vec2( ps.x, -ps.y)).rgb;
    vec3 sw = texture(Source, base + vec2(-ps.x,  ps.y)).rgb;
    vec3 se = texture(Source, base + vec2( ps.x,  ps.y)).rgb;

    vec3 outCol = c;
    if (px.x < 0.5 && px.y < 0.5 && dot(abs(n - w), vec3(1.0)) < 0.25 && dot(abs(c - nw), vec3(1.0)) > 0.15) {
        outCol = mix(c, 0.5 * (n + w), clamp(1.0 - (px.x + px.y), 0.0, 0.75));
    } else if (px.x >= 0.5 && px.y < 0.5 && dot(abs(n - e), vec3(1.0)) < 0.25 && dot(abs(c - ne), vec3(1.0)) > 0.15) {
        outCol = mix(c, 0.5 * (n + e), clamp((px.x - px.y), 0.0, 0.75));
    } else if (px.x < 0.5 && px.y >= 0.5 && dot(abs(s - w), vec3(1.0)) < 0.25 && dot(abs(c - sw), vec3(1.0)) > 0.15) {
        outCol = mix(c, 0.5 * (s + w), clamp((px.y - px.x), 0.0, 0.75));
    } else if (px.x >= 0.5 && px.y >= 0.5 && dot(abs(s - e), vec3(1.0)) < 0.25 && dot(abs(c - se), vec3(1.0)) > 0.15) {
        outCol = mix(c, 0.5 * (s + e), clamp((px.x + px.y - 1.0), 0.0, 0.75));
    }
    FragColor = vec4(outCol, 1.0);
}
