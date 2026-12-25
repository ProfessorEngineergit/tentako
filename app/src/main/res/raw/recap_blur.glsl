#version 300 es
precision highp float;
uniform sampler2D uTex;
uniform vec2 uStep; // one texel along the way, 0 = only take the bright parts
uniform float uCut;
in vec2 vUv;
out vec4 frag;
void main() {
    vec3 c = vec3(0);
    if (uCut > 0.) {
        for (int i = 0; i < 4; i++) c += min(texture(uTex, vUv + (vec2(i & 1, i >> 1) - .5) * uStep).rgb, vec3(12)) * .25;
        float l = max(c.r, max(c.g, c.b));
        frag = vec4(c * smoothstep(uCut * .6, uCut * 2., l), 1);
        return;
    }
    float w = 0.;
    for (int i = -6; i <= 6; i++) { float g = exp(-float(i * i) / 14.); c += texture(uTex, vUv + uStep * float(i) * 1.35).rgb * g; w += g; }
    frag = vec4(c / w, 1);
}
