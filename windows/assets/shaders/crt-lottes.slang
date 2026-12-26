#version 450

layout(std140, set = 0, binding = 0) uniform UBO {
    mat4 MVP;
} global;

layout(push_constant) uniform Push {
    vec4 SourceSize;
    vec4 OriginalSize;
    vec4 OutputSize;
    uint FrameCount;
    float hardScan;
    float maskDark;
    float maskLight;
} params;

#pragma parameter hardScan "Scanline Hardness" 0.22 0.05 0.5 0.02
#pragma parameter maskDark "Mask Dark" 0.86 0.4 1.0 0.05
#pragma parameter maskLight "Mask Light" 1.12 1.0 1.4 0.05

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
    vec2 dx = vec2(params.SourceSize.z, 0.0);
    vec3 c0 = texture(Source, vTexCoord - dx).rgb;
    vec3 c1 = texture(Source, vTexCoord).rgb;
    vec3 c2 = texture(Source, vTexCoord + dx).rgb;
    vec3 sharp = clamp(c1 * 1.16 - 0.08 * (c0 + c2), 0.0, 1.0);
    float scan = 1.0 - params.hardScan * (0.5 - 0.5 * cos(vTexCoord.y * params.OriginalSize.y * 6.2831853));
    float tri = fract(gl_FragCoord.x / 3.0);
    vec3 mask = tri < 0.333 ? vec3(params.maskLight, params.maskDark, params.maskDark)
              : tri < 0.666 ? vec3(params.maskDark, params.maskLight, params.maskDark)
                            : vec3(params.maskDark, params.maskDark, params.maskLight);
    FragColor = vec4(clamp(sharp * scan * mask, 0.0, 1.0), 1.0);
}
