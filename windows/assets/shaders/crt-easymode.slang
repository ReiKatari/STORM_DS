#version 450

#pragma parameter EASY_SCAN_STRENGTH "Scanline Strength" 0.45 0.0 0.90 0.05
#pragma parameter EASY_MASK_STRENGTH "Mask Strength" 0.28 0.0 0.70 0.04
#pragma parameter EASY_BRIGHT_BOOST "Brightness Boost" 1.18 0.90 1.50 0.02

layout(std140, set = 0, binding = 0) uniform UBO {
    mat4 MVP;
} global;

layout(push_constant) uniform Push {
    vec4 SourceSize;
    vec4 OriginalSize;
    vec4 OutputSize;
    uint FrameCount;
    float EASY_SCAN_STRENGTH;
    float EASY_MASK_STRENGTH;
    float EASY_BRIGHT_BOOST;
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
    vec2 pix = vTexCoord * params.SourceSize.xy;
    vec2 f = fract(pix);
    vec2 uv = (floor(pix) + smoothstep(0.0, 1.0, f)) * params.SourceSize.zw;
    vec3 col = texture(Source, uv).rgb;
    float scan = 1.0 - params.EASY_SCAN_STRENGTH * pow(sin(f.y * 3.14159265), 2.0);
    float m = 1.0 - params.EASY_MASK_STRENGTH * step(1.5, mod(gl_FragCoord.x, 3.0));
    FragColor = vec4(clamp(col * scan * m * params.EASY_BRIGHT_BOOST, 0.0, 1.0), 1.0);
}
