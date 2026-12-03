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

float to_linear_1(float c) {
    return (c <= 0.04045) ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4);
}

vec3 to_linear(vec3 c) {
    return vec3(to_linear_1(c.r), to_linear_1(c.g), to_linear_1(c.b));
}

float to_srgb_1(float c) {
    return (c < 0.0031308) ? c * 12.92 : 1.055 * pow(c, 0.41666) - 0.055;
}

vec3 to_srgb(vec3 c) {
    return vec3(to_srgb_1(c.r), to_srgb_1(c.g), to_srgb_1(c.b));
}

vec3 fetch_tex(vec2 pos, vec2 off) {
    vec2 p = (floor(pos * params.SourceSize.xy + off) + 0.5) * params.SourceSize.zw;
    if (max(abs(p.x - 0.5), abs(p.y - 0.5)) > 0.5) return vec3(0.0);
    return to_linear(texture(Source, p).rgb);
}

vec2 dist_uv(vec2 pos) {
    pos = pos * params.SourceSize.xy;
    return -(pos - floor(pos) - vec2(0.5));
}

float gaus(float pos, float scale) {
    return exp2(scale * pos * pos);
}

vec3 horz3(vec2 pos, float off) {
    vec3 b = fetch_tex(pos, vec2(-1.0, off));
    vec3 c = fetch_tex(pos, vec2( 0.0, off));
    vec3 d = fetch_tex(pos, vec2( 1.0, off));
    float dst = dist_uv(pos).x;
    float scale = -3.0;
    float wb = gaus(dst - 1.0, scale);
    float wc = gaus(dst + 0.0, scale);
    float wd = gaus(dst + 1.0, scale);
    return (b * wb + c * wc + d * wd) / (wb + wc + wd);
}

vec3 horz5(vec2 pos, float off) {
    vec3 a = fetch_tex(pos, vec2(-2.0, off));
    vec3 b = fetch_tex(pos, vec2(-1.0, off));
    vec3 c = fetch_tex(pos, vec2( 0.0, off));
    vec3 d = fetch_tex(pos, vec2( 1.0, off));
    vec3 e = fetch_tex(pos, vec2( 2.0, off));
    float dst = dist_uv(pos).x;
    float scale = -3.0;
    float wa = gaus(dst - 2.0, scale);
    float wb = gaus(dst - 1.0, scale);
    float wc = gaus(dst + 0.0, scale);
    float wd = gaus(dst + 1.0, scale);
    float we = gaus(dst + 2.0, scale);
    return (a * wa + b * wb + c * wc + d * wd + e * we) / (wa + wb + wc + wd + we);
}

float scan_w(vec2 pos, float off) {
    float dst = dist_uv(pos).y;
    return gaus(dst + off, -8.0);
}

vec3 tri(vec2 pos) {
    vec3 a = horz3(pos, -1.0);
    vec3 b = horz5(pos,  0.0);
    vec3 c = horz3(pos,  1.0);
    float wa = scan_w(pos, -1.0);
    float wb = scan_w(pos,  0.0);
    float wc = scan_w(pos,  1.0);
    return a * wa + b * wb + c * wc;
}

vec2 warp_uv(vec2 pos) {
    pos = pos * 2.0 - 1.0;
    pos *= vec2(1.0 + (pos.y * pos.y) * (1.0 / 32.0), 1.0 + (pos.x * pos.x) * (1.0 / 24.0));
    return pos * 0.5 + 0.5;
}

vec3 aperture_mask(vec2 frag_coord) {
    float mx = fract(frag_coord.x / 3.0);
    vec3 mask = vec3(0.55);
    if (mx < 0.333) mask.r = 1.15;
    else if (mx < 0.666) mask.g = 1.15;
    else mask.b = 1.15;
    return mask;
}

void main() {
    vec2 pos = warp_uv(vTexCoord);
    if (pos.x < 0.0 || pos.x > 1.0 || pos.y < 0.0 || pos.y > 1.0) {
        FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec2 out_pos = vTexCoord * params.OutputSize.xy;
    vec3 col = tri(pos) * aperture_mask(out_pos) * 1.15;
    FragColor = vec4(clamp(to_srgb(col), 0.0, 1.0), 1.0);
}
