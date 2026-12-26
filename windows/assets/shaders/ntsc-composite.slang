#version 450

#pragma parameter NTSC_CHROMA_BLEED "Chroma Bleed" 0.45 0.0 1.0 0.05
#pragma parameter NTSC_FRINGE "Color Fringe" 0.35 0.0 1.0 0.05

layout(std140, set = 0, binding = 0) uniform UBO {
    mat4 MVP;
} global;

layout(push_constant) uniform Push {
    vec4 SourceSize;
    vec4 OriginalSize;
    vec4 OutputSize;
    uint FrameCount;
    float NTSC_CHROMA_BLEED;
    float NTSC_FRINGE;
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
    float dx = params.SourceSize.z * params.NTSC_FRINGE;
    vec3 l = texture(Source, vTexCoord - vec2(dx, 0.0)).rgb;
    vec3 c = texture(Source, vTexCoord).rgb;
    vec3 r = texture(Source, vTexCoord + vec2(dx, 0.0)).rgb;
    vec3 blurred = (l + c + c + r) * 0.25;
    float yC = dot(c, vec3(0.299, 0.587, 0.114));
    vec3 chroma = blurred - vec3(dot(blurred, vec3(0.299, 0.587, 0.114)));
    vec3 col = mix(c, vec3(yC) + chroma, params.NTSC_CHROMA_BLEED);
    col.r = mix(col.r, r.r, 0.15 * params.NTSC_FRINGE);
    col.b = mix(col.b, l.b, 0.15 * params.NTSC_FRINGE);
    FragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
