// racing ahead: stars that stretch, or everything the current carries
uniform float uRush;
void main() {
    vec2 uv = screen(), q = uv - vec2(.10 * sin(uClock * .8), -.02 + .06 * cos(uClock * .6));
    float r = length(q), a = atan(q.y, q.x) / TAU;
    vec3 c = uSea > .5 ? sea(normalize(vec3(uv * .5, -1.))) * .8 : vec3(.0045, .0048, .0058);
    for (int i = 0; i < 5; i++) {
        float fi = float(i), n = 40. + fi * 34., k = floor(a * n + fi * .37), h = hash(vec3(k, fi, 1.)), h2 = hash(vec3(k, fi, 2.));
        float z = (.10 + .12 * h) / (r + .015) + uClock * (.9 + 1.2 * h2) * (1. + uRush), f = fract(-z * .5 + h);
        float len = mix(9., 26., h2), tail = pow(f, len) * smoothstep(1., .985, f), w = abs(fract(a * n + fi * .37) - .5) * r * TAU / n * 2.;
        float wide = mix(.0011, .0032, h * h) * (.35 + r);
        vec3 g = mix(vec3(.86, .90, 1.), vec3(1., .84, .66), h2);
        if (uSea > .5) g = vec3(.50, .56, .52) * .55;
        c += g * tail * smoothstep(wide * 1.7, wide * .5, w) * step(.42, h) * smoothstep(.05, .5, r) * (.35 + h2);
    }
    vec3 ro = vec3(0, 0, 11), rd = ray(uv, ro, vec3(0), 2.2, 0.);
    frag = vec4(withOctopus(c, ro, rd), 1);
}
