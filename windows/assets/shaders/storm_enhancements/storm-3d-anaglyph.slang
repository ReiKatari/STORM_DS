#version 450

layout(std140, set = 0, binding = 0) uniform UBO {
    mat4 MVP;
} global;

layout(push_constant) uniform Push {
    vec4 SourceSize;
    vec4 OriginalSize;
    vec4 OutputSize;
    uint FrameCount;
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

float estimateDepth(vec2 uv, vec2 texel) {
    vec2 cu = clamp(uv, vec2(0.001), vec2(0.999));
    vec3 c = texture(Source, cu).rgb;
    float lum = dot(c, vec3(0.2126, 0.7152, 0.0722));
    vec2 uvB = clamp(cu + vec2(0.0, texel.y * 2.0), vec2(0.001), vec2(0.999));
    float lumB = dot(texture(Source, uvB).rgb, vec3(0.2126, 0.7152, 0.0722));
    float grad = clamp(abs(lum - lumB) * 2.0, 0.0, 0.35);
    float yCue = smoothstep(0.10, 0.95, cu.y) * 0.35;
    return clamp(lum * 0.55 + yCue + grad, 0.0, 1.0);
}

void main() {
    vec2 texel = params.SourceSize.zw;
    float depth = estimateDepth(vTexCoord, texel);
    float disparity = (depth - 0.45) * 0.011;

    vec3 leftSrgb  = texture(Source, clamp(vTexCoord + vec2(-disparity, 0.0), vec2(0.001), vec2(0.999))).rgb;
    vec3 rightSrgb = texture(Source, clamp(vTexCoord + vec2( disparity, 0.0), vec2(0.001), vec2(0.999))).rgb;

    vec3 leftLin  = pow(max(leftSrgb, vec3(0.0)), vec3(2.2));
    vec3 rightLin = pow(max(rightSrgb, vec3(0.0)), vec3(2.2));

    vec3 anaglyphLin;
    anaglyphLin.r = clamp(dot(leftLin, vec3(0.4561, 0.50048, 0.17638)) + dot(rightLin, vec3(-0.04347, -0.08794, -0.00156)), 0.0, 1.0);
    anaglyphLin.g = clamp(dot(leftLin, vec3(-0.04008, -0.03782, -0.01576)) + dot(rightLin, vec3(0.37848, 0.73364, -0.01845)), 0.0, 1.0);
    anaglyphLin.b = clamp(dot(leftLin, vec3(-0.01522, -0.02059, -0.00547)) + dot(rightLin, vec3(-0.07215, -0.11296, 1.2264)), 0.0, 1.0);
    FragColor = vec4(pow(anaglyphLin, vec3(1.0 / 2.2)), 1.0);
}
