#version 450

#pragma parameter VHS_SHIFT "Chroma Shift" 0.65 0.0 2.0 0.1
#pragma parameter VHS_NOISE "Tape Grain" 0.04 0.0 0.15 0.01

layout(std140, set = 0, binding = 0) uniform UBO {
    mat4 MVP;
} global;

layout(push_constant) uniform Push {
    vec4 SourceSize;
    vec4 OriginalSize;
    vec4 OutputSize;
    uint FrameCount;
    float VHS_SHIFT;
    float VHS_NOISE;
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

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    float off = params.SourceSize.z * params.VHS_SHIFT;
    float r = texture(Source, vTexCoord + vec2(off, 0.0)).r;
    float g = texture(Source, vTexCoord).g;
    float b = texture(Source, vTexCoord - vec2(off, 0.0)).b;
    float grain = (hash(vTexCoord * params.OutputSize.xy + float(params.FrameCount % 120u)) - 0.5) * params.VHS_NOISE;
    float scan = 0.94 + 0.06 * sin(vTexCoord.y * params.OriginalSize.y * 6.2831853);
    FragColor = vec4(clamp(vec3(r, g, b) * scan + grain, 0.0, 1.0), 1.0);
}
