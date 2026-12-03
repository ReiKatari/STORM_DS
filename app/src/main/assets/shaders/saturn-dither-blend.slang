#version 450

layout(push_constant) uniform Push {
    vec4 SourceSize;
    vec4 OriginalSize;
    vec4 OutputSize;
    uint FrameCount;
} params;

layout(std140, set = 0, binding = 0) uniform UBO {
    mat4 MVP;
} global;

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

// Sega Saturn Mesh Transparency & Dither Smoothing (4-tap GPU-safe filter)
void main() {
    vec2 dx = vec2(params.SourceSize.z, 0.0);
    vec3 c  = texture(Source, vTexCoord).rgb;
    vec3 l  = texture(Source, vTexCoord - dx).rgb;
    vec3 r  = texture(Source, vTexCoord + dx).rgb;
    float edgeLR = length(l - r);
    float edgeC  = length(c - 0.5 * (l + r));
    // Blend checkerboard dither meshes while preserving sharp edges
    float blend = smoothstep(0.06, 0.25, edgeC) * (1.0 - smoothstep(0.04, 0.16, edgeLR));
    vec3 col = mix(c, 0.5 * c + 0.25 * (l + r), blend * 0.85);
    FragColor = vec4(col, 1.0);
}
