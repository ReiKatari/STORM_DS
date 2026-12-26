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

// Lightweight 4-tap Sega Saturn Composite NTSC + Soft Scanlines
void main() {
    vec2 dx = vec2(params.SourceSize.z * 0.75, 0.0);
    vec3 c = texture(Source, vTexCoord).rgb;
    vec3 l = texture(Source, vTexCoord - dx).rgb;
    vec3 r = texture(Source, vTexCoord + dx).rgb;
    // Slight chroma bleed typical of Saturn composite output (blends mesh transparency)
    vec3 yiq = vec3(
        dot(c, vec3(0.299, 0.587, 0.114)),
        dot(0.5 * c + 0.25 * (l + r), vec3(0.596, -0.274, -0.322)),
        dot(0.5 * c + 0.25 * (l + r), vec3(0.211, -0.523, 0.312))
    );
    vec3 rgb = vec3(
        yiq.x + 0.956 * yiq.y + 0.621 * yiq.z,
        yiq.x - 0.272 * yiq.y - 0.647 * yiq.z,
        yiq.x - 1.106 * yiq.y + 1.703 * yiq.z
    );
    float scan = 0.90 + 0.10 * cos(vTexCoord.y * params.SourceSize.y * 6.2831853);
    FragColor = vec4(clamp(rgb * scan, 0.0, 1.0), 1.0);
}
