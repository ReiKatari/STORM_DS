#version 450

layout(std140, set = 0, binding = 0) uniform UBO {
    mat4 MVP;
} global;

layout(push_constant) uniform Push {
    vec4 SourceSize;
    vec4 OriginalSize;
    vec4 OutputSize;
    uint FrameCount;
    float RSUBPIX_R;
    float GSUBPIX_G;
    float BSUBPIX_B;
    float GAIN;
    float AMBIENT;
} params;

#pragma parameter RSUBPIX_R "Red Subpixel" 1.0 0.0 1.0 0.05
#pragma parameter GSUBPIX_G "Green Subpixel" 1.0 0.0 1.0 0.05
#pragma parameter BSUBPIX_B "Blue Subpixel" 1.0 0.0 1.0 0.05
#pragma parameter GAIN "LCD Gain" 1.15 0.5 2.0 0.05
#pragma parameter AMBIENT "Ambient Light" 0.08 0.0 0.5 0.02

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
    vec2 sub = fract(vTexCoord * params.OriginalSize.xy);
    vec3 raw = texture(Source, vTexCoord).rgb;
    float rowMask = smoothstep(0.0, 0.16, sub.y) * (1.0 - smoothstep(0.84, 1.0, sub.y));
    vec3 subMask = vec3(
        smoothstep(0.02, 0.14, sub.x) * (1.0 - smoothstep(0.28, 0.36, sub.x)) * params.RSUBPIX_R,
        smoothstep(0.32, 0.44, sub.x) * (1.0 - smoothstep(0.60, 0.68, sub.x)) * params.GSUBPIX_G,
        smoothstep(0.64, 0.76, sub.x) * (1.0 - smoothstep(0.92, 0.99, sub.x)) * params.BSUBPIX_B
    );
    vec3 blended = raw * mix(vec3(0.45), vec3(0.55) + subMask * 0.90, rowMask) * params.GAIN + vec3(params.AMBIENT * 0.08);
    FragColor = vec4(clamp(blended, 0.0, 1.0), 1.0);
}
