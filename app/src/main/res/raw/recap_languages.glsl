// up to three worlds, one per language
uniform vec3 uEye, uAim;
uniform vec4 uWorld[3]; // position and radius
uniform float uRoll;

vec3 world(vec3 p, vec3 n, vec3 v, vec3 col, float seed, vec3 L) {
    vec3 q = n * rotY(uClock * .09 + seed * 2.);
    float e = .012, h, dif;
    if (uSea > .5) {
        // brain coral
        vec3 b = q * 5.2 + .9 * vec3(swell(q * 2.2 + seed), swell(q * 2.2 + seed + 5.), swell(q * 2.2 + seed + 9.));
        float g[4];
        for (int i = 0; i < 4; i++) { vec3 o = i == 0 ? vec3(0) : i == 1 ? vec3(e, 0, 0) : i == 2 ? vec3(0, e, 0) : vec3(0, 0, e); g[i] = smoothstep(.02, .30, abs(swell((b + o) * 2.1))); }
        vec3 nn = normalize(n - vec3(g[1] - g[0], g[2] - g[0], g[3] - g[0]) / e * .020 * mat3(1));
        dif = sat(dot(nn, L));
        vec3 s = mix(col * .55, mix(col, vec3(.75, .70, .60), .25), g[0]) * (.8 + .4 * noise(q * 60.));
        return s * (SUN * 1.9 * dif * (.55 + .45 * g[0]) + vec3(.07, .12, .13) * (1. + n.y) * (.4 + .6 * g[0]));
    }
    float kind = hash(seed + 4.);
    vec3 warp = q * 1.6 + 1.1 * fbm(q * 2. + seed * 7.);
    h = fbm(warp * 1.5 + seed * 13.);
    vec3 nn = normalize(n + 1.5 * (h - vec3(fbm((warp + vec3(e, 0, 0)) * 1.5 + seed * 13.), fbm((warp + vec3(0, e, 0)) * 1.5 + seed * 13.), fbm((warp + vec3(0, 0, e)) * 1.5 + seed * 13.))) / e * .06);
    vec3 dust = mix(col, vec3(.55, .50, .44), .45);
    vec3 s = mix(col * .28, dust, smoothstep(.32, .68, h + .08 * (noise(q * 30.) - .5)));
    if (kind > .5) {
        float bands = fbm(vec3(q.x * .8, q.y * 8. + h * 1.4, q.z * .8) + seed);
        s = mix(col * .42, mix(dust, vec3(.8, .76, .68), .4), smoothstep(.28, .72, bands)); nn = n;
    }
    dif = sat(dot(nn, L)) * smoothstep(-.04, .12, dot(n, L));
    float air = pow(1. - sat(dot(n, v)), 4.) * sat(dot(n, L) + .15);
    return s * SUN * 2.1 * dif + s * .010 + mix(dust, vec3(.5, .6, .75), .5) * air * .5;
}
void main() {
    vec2 uv = screen();
    vec3 ro = uEye, rd = ray(uv, ro, uAim, 1.9, uRoll), L = normalize(vec3(-.74, .44, .42));
    vec3 c = sky(rd);
    float near = 1e5;
    for (int i = 0; i < 3; i++) {
        if (float(i) >= uLangs) break;
        vec4 w = uWorld[i]; vec3 col = uLang[i].rgb;
        vec2 h = ball(ro, rd, w.xyz, w.w);
        if (h.x > 0. && h.x < near) {
            vec3 p = ro + rd * h.x, n = (p - w.xyz) / w.w;
            c = world(p, n, -rd, col, float(i) + 1., L);
            c = mix(sky(rd), c, smoothstep(0., .05, dot(n, -rd)));
            near = h.x;
        }
        if (i == 0 && uSea < .5) {
            vec3 rn = normalize(vec3(.32, 1., .22)); float t = dot(w.xyz - ro, rn) / dot(rd, rn);
            vec3 p = ro + rd * t - w.xyz; float r = length(p) / w.w;
            if (t > 0. && t < near && r > 1.35 && r < 2.25) {
                float g = fbm(vec3(r * 17., 1., 3.)) * smoothstep(1.35, 1.45, r) * smoothstep(2.25, 2., r);
                g *= .55 + .45 * smoothstep(.35, .6, noise(vec3(r * 40., 0, 9.)));
                float shade = ball(p + w.xyz, L, w.xyz, w.w).y > 0. ? .06 : 1.;
                c = mix(c, vec3(.52, .47, .40) * (.6 + .6 * g) * shade * SUN, sat(g * 1.2));
            }
        }
    }
    frag = vec4(c, 1);
}
