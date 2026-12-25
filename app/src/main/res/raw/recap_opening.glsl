uniform float uRush; // 0 drifting, 1 racing off
void main() {
    vec2 uv = screen();
    vec3 ro = vec3(sin(uBar * .5) * 1.1, .3, 10.5), rd = ray(uv, ro, vec3(0, .3, 0), 2.2, sin(uBar * .7) * .05);
    vec3 d = rd; d.yz *= rot(-uBar * .16 - uRush * .8);
    vec3 c = sky(normalize(d));
    // everything streaks past once it takes off
    float col = floor(uv.x * 46.), h = hash(col);
    float s = fract(uv.y * (.35 + .4 * h) * .5 + uClock * (.6 + 1.6 * h) * (1. + 2.5 * uRush) + h * 9.);
    float w = smoothstep(.5, .0, abs(fract(uv.x * 46.) - .5));
    c += mix(vec3(.75, .78, .8), uA, .3) * pow(s, 18.) * w * step(.55, h) * uRush * .7;
    c = withOctopus(c, ro, rd);
    frag = vec4(c, 1);
}
