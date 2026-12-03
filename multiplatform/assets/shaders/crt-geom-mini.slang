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

vec2 curve_uv(vec2 uv) {
    vec2 c = uv - 0.5;
    float r2 = dot(c, c);
    c *= 1.0 + 0.14 * r2 + 0.04 * r2 * r2;
    return c * 1.02 + 0.5;
}

float corner_mask(vec2 uv) {
    vec2 d = abs(uv - 0.5) - vec2(0.475);
    vec2 q = max(d, 0.0);
    float dist = length(q) + min(max(d.x, d.y), 0.0);
    return 1.0 - smoothstep(0.015, 0.025, dist);
}

void main() {
    vec2 uv = curve_uv(vTexCoord);
    float mask_edge = corner_mask(uv);
    if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0 || mask_edge <= 0.001) {
        FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    vec2 tex_pos = uv * params.SourceSize.xy - 0.5;
    vec2 fp = floor(tex_pos);
    vec2 f = tex_pos - fp;
    vec2 f_sharp = f * f * (3.0 - 2.0 * f);
    vec2 sample_uv = (fp + 0.5 + f_sharp) * params.SourceSize.zw;

    vec3 c = pow(texture(Source, sample_uv).rgb, vec3(2.2));
    vec3 c_prev = pow(texture(Source, clamp(sample_uv - vec2(0.0, params.SourceSize.w), 0.0, 1.0)).rgb, vec3(2.2));

    float y_dist = abs(f.y - 0.5);
    float w0 = exp(-10.0 * y_dist * y_dist);
    float w1 = exp(-10.0 * (1.0 - y_dist) * (1.0 - y_dist));
    vec3 scan = mix(c * 0.72, c * w0 + c_prev * w1, 0.78);

    float grille = 0.88 + 0.12 * sin(vTexCoord.x * params.OutputSize.x * 3.14159265);
    vec3 out_col = pow(clamp(scan * grille * 1.18, 0.0, 1.0), vec3(1.0 / 2.2));
    FragColor = vec4(out_col * mask_edge, 1.0);
}
