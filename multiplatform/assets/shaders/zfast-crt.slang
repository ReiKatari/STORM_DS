#version 450

#pragma parameter ZFAST_SCAN "Scanline Darkness" 0.35 0.0 0.80 0.05
#pragma parameter ZFAST_MASK "Mask Darkness" 0.18 0.0 0.60 0.03

layout(std140, set = 0, binding = 0) uniform UBO {
    mat4 MVP;
} global;

layout(push_constant) uniform Push {
    vec4 SourceSize;
    vec4 OriginalSize;
    vec4 OutputSize;
    uint FrameCount;
    float ZFAST_SCAN;
    float ZFAST_MASK;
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
    vec2 tc = vTexCoord * params.SourceSize.xy;
    vec2 i = floor(tc);
    vec2 f = tc - i;
    f = f * f * (3.0 - 2.0 * f);
    vec3 col = texture(Source, (i + f + 0.5) * params.SourceSize.zw).rgb;
    float scan = 1.0 - params.ZFAST_SCAN * abs(sin(tc.y * 3.14159265));
    float mask = 1.0 - params.ZFAST_MASK * step(1.0, mod(gl_FragCoord.x, 2.0));
    FragColor = vec4(col * scan * mask * 1.12, 1.0);
}
