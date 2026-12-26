#pragma parameter DOT_GAMMA "Dot Gamma" 2.4 1.0 4.0 0.05
#pragma parameter DOT_SHINE "Dot Shine" 0.05 0.0 0.3 0.01
#pragma parameter DOT_CONTRAST "Dot Contrast" 1.0 0.5 1.5 0.05

#if defined(VERTEX)
attribute vec4 VertexCoord;
attribute vec4 TexCoord;
uniform mat4 MVPMatrix;
uniform vec2 OutputSize;
uniform vec2 TextureSize;
uniform vec2 InputSize;
varying vec2 TEX0;
varying vec2 pixel_no;
void main() {
    gl_Position = MVPMatrix * VertexCoord;
    TEX0 = TexCoord.xy;
    pixel_no = TEX0 * TextureSize;
}
#elif defined(FRAGMENT)
precision mediump float;
uniform sampler2D Texture;
uniform vec2 OutputSize;
uniform vec2 TextureSize;
uniform vec2 InputSize;
varying vec2 TEX0;
varying vec2 pixel_no;
#ifdef PARAMETER_UNIFORM
uniform float DOT_GAMMA;
uniform float DOT_SHINE;
uniform float DOT_CONTRAST;
#else
#define DOT_GAMMA 2.4
#define DOT_SHINE 0.05
#define DOT_CONTRAST 1.0
#endif

float dist(vec2 coord, vec2 source) {
    vec2 delta = coord - source;
    return sqrt(dot(delta, delta));
}

float color_bloom(vec3 color) {
    const vec3 gray_coeff = vec3(0.30, 0.59, 0.11);
    float bright = dot(color, gray_coeff);
    return mix(1.0 + DOT_SHINE, 1.0 - DOT_SHINE, bright);
}

vec3 lookup(vec2 offset, vec2 pixel_coord, vec2 tex_coord) {
    vec2 coord = (floor(pixel_coord + offset) + vec2(0.5)) / TextureSize;
    vec3 col = texture2D(Texture, coord).rgb;
    float delta = dist(fract(pixel_coord), offset + vec2(0.5));
    return col * exp(-DOT_GAMMA * delta * delta * color_bloom(col));
}

void main() {
    vec3 mid = lookup(vec2(0.0, 0.0), pixel_no, TEX0);
    vec3 right = lookup(vec2(1.0, 0.0), pixel_no, TEX0);
    vec3 left = lookup(vec2(-1.0, 0.0), pixel_no, TEX0);
    vec3 up = lookup(vec2(0.0, -1.0), pixel_no, TEX0);
    vec3 down = lookup(vec2(0.0, 1.0), pixel_no, TEX0);
    vec3 res = (mid + 0.18 * (right + left + up + down)) * DOT_CONTRAST;
    vec2 grid = abs(fract(pixel_no) - 0.5) * 2.0;
    float dotMask = mix(0.84, 1.04, smoothstep(0.95, 0.45, max(grid.x, grid.y)));
    gl_FragColor = vec4(clamp(res * dotMask, 0.0, 1.0), 1.0);
}
#endif
