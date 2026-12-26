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
    vec2 t = params.SourceSize.zw;
    vec2 base = (floor(vTexCoord * params.SourceSize.xy) + 0.5) * t;
    vec2 fp = fract(vTexCoord * params.SourceSize.xy);
    vec3 E = texture(Source, base).rgb;
    vec3 B = texture(Source, base + vec2(0.0, -t.y)).rgb;
    vec3 D = texture(Source, base + vec2(-t.x, 0.0)).rgb;
    vec3 F = texture(Source, base + vec2(t.x, 0.0)).rgb;
    vec3 H = texture(Source, base + vec2(0.0, t.y)).rgb;
    vec3 outCol = E;
    if (distance(B, H) > 0.04 && distance(D, F) > 0.04) {
        if (fp.x < 0.5 && fp.y < 0.5 && distance(D, B) < 0.04) outCol = D;
        else if (fp.x >= 0.5 && fp.y < 0.5 && distance(B, F) < 0.04) outCol = F;
        else if (fp.x < 0.5 && fp.y >= 0.5 && distance(D, H) < 0.04) outCol = D;
        else if (fp.x >= 0.5 && fp.y >= 0.5 && distance(H, F) < 0.04) outCol = F;
    }
    FragColor = vec4(outCol, 1.0);
}
