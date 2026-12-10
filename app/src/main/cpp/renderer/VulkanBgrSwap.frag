#version 450

layout(location = 0) in vec2 texcoord;
layout(location = 0) out vec4 out_color;

layout(set = 0, binding = 0) uniform sampler2D uInputTexture;

layout(push_constant) uniform PushConstants {
    vec4 uvRect; // xy: uv offset, zw: uv scale
    vec4 p1;
    vec4 p2;
    vec4 p3;
};

void main()
{
    vec2 uv = clamp(uvRect.xy + texcoord * uvRect.zw, vec2(0.0), vec2(1.0));
    vec4 s = texture(uInputTexture, uv);
    out_color = vec4(s.bgr, 1.0);
}
