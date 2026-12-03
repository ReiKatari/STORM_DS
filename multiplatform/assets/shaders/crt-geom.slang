#version 450

layout(std140, set = 0, binding = 0) uniform UBO {
    mat4 MVP;
} global;

layout(push_constant) uniform Push {
    vec4 SourceSize;
    vec4 OriginalSize;
    vec4 OutputSize;
    uint FrameCount;
    float CRTgamma;
    float monitorgamma;
} params;

#pragma parameter CRTgamma "CRT Gamma" 2.2 1.0 3.5 0.1
#pragma parameter monitorgamma "Display Gamma" 2.0 1.0 3.0 0.1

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
    vec2 cc = vTexCoord - 0.5;
    float d = dot(cc, cc) * 0.12;
    vec2 uv = vTexCoord + cc * d;
    if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {
        FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec3 c = texture(Source, uv).rgb;
    float scan = 0.80 + 0.20 * sin(uv.y * params.OriginalSize.y * 6.2831853);
    float grille = mix(0.92, 1.06, sin(gl_FragCoord.x * 2.1) * 0.5 + 0.5);
    vec3 res = pow(max(c, vec3(0.0)), vec3(params.CRTgamma / params.monitorgamma)) * scan * grille;
    FragColor = vec4(clamp(res, 0.0, 1.0), 1.0);
}
