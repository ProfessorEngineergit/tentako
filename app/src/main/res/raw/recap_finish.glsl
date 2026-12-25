#version 300 es
precision highp float;
uniform sampler2D uTex, uGlowA, uGlowB;
uniform float uClock, uFade, uWarp, uShade, uFoot, uBloom;
in vec2 vUv;
out vec4 frag;
vec3 film(vec3 x) { return clamp(x * (2.51 * x + .03) / (x * (2.43 * x + .59) + .14), 0., 1.); }
void main() {
    vec2 q = vUv - .5; float r = dot(q, q);
    vec3 c = vec3(0);
    if (uWarp > .003) {
        // the cut: a short push forward, smeared like a slow shutter would
        for (int i = 0; i < 12; i++) c += texture(uTex, .5 + q * (1. - uWarp * float(i) * .022)).rgb;
        c /= 12.;
    } else c = texture(uTex, vUv).rgb;
    c += texture(uGlowA, vUv).rgb * uBloom + texture(uGlowB, vUv).rgb * uBloom * 1.1;
    // calmer behind the words
    c *= 1. - uShade * smoothstep(.34, .0, abs(vUv.y - .76));
    c *= 1. - uFoot * smoothstep(.22, .04, vUv.y);
    c *= 1. - .55 * r;
    c = pow(film(c * .95), vec3(1. / 2.2));
    float n = fract(sin(dot(vUv * 917. + fract(uClock) * 31., vec2(12.9898, 78.233))) * 43758.5453) - .5;
    frag = vec4((c + n * (.030 - .018 * dot(c, vec3(.33)))) * uFade, 1);
}
