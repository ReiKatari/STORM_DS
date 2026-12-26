#version 450

layout(std140, set = 0, binding = 0) uniform UBO {
    mat4 MVP;
} global;

layout(push_constant) uniform Push {
    vec4 SourceSize;
    vec4 OriginalSize;
    vec4 OutputSize;
    uint FrameCount;
    float BORDERMULT;
    float GBBRIGHTNESS;
} params;

#pragma parameter BORDERMULT "LCD Border" 14.0 0.0 24.0 1.0
#pragma parameter GBBRIGHTNESS "LCD Brightness" 1.06 0.6 1.4 0.02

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
    vec2 px = vTexCoord * params.OriginalSize.xy;
    vec2 f = fract(px);
    vec2 dist = abs(f - 0.5);
    float border = clamp(1.0 - params.BORDERMULT * 0.03 * max(dist.x, dist.y), 0.74, 1.0);
    vec3 color = texture(Source, vTexCoord).rgb * border * params.GBBRIGHTNESS;
    FragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
