// above a world in the first light, or over a glowing reef
uniform float uRise;
uniform float uVisit; // bars since the first name, one passes for each

// shooting stars, or jellyfish on their way up
vec3 visitors(vec2 uv) {
    vec3 c = vec3(0);
    if (uVisit < 0.) return c;
    for (int i = 0; i < 3; i++) {
        float fi = float(i), t = uVisit - fi * .5;
        if (uSea > .5) {
            float s = .055 + .03 * hash(fi + 2.); vec2 at = vec2((i == 1 ? .47 : i == 0 ? .22 : .36) + .04 * sin(uClock * .5 + fi * 2.), -.75 + .17 * uVisit + fi * .2), q = (uv - at) / s;
            float pulse = 1. + .13 * sin(uClock * 3.2 + fi * 2.); q.x /= pulse;
            float bell = length(q * vec2(1., q.y > 0. ? 1.15 : 2.6)), inside = smoothstep(1., .9, bell);
            float rib = .75 + .25 * cos(q.x * 16. / max(.3, sqrt(max(1. - q.y * q.y, .05))));
            vec3 g = vec3(.40, .46, .44);
            c += g * inside * (.07 + .30 * pow(sat(bell), 5.) + .10 * sat(q.y)) * rib;
            for (int k = 0; k < 5; k++) {
                float fk = float(k) - 2., y = sat((-q.y - .1) / 3.6), x = fk * .32 * (1. - .4 * y) + .28 * y * sin(q.y * 1.7 + uClock * 2.2 + fk);
                c += g * exp(-pow((q.x - x) * 13., 2.)) * step(q.y, -.1) * pow(1. - y, 1.5) * .13;
            }
        } else if (t > 0. && t < .9) {
            float go = t / .9; vec2 dir = normalize(vec2(-1., -.42 - .1 * fi)), at = vec2(.75 - .1 * fi, .95 - .30 * fi) + dir * go * 1.9, q = uv - at;
            float side = dot(q, -dir), along = max(side, 0.), off = abs(dot(q, vec2(-dir.y, dir.x)));
            c += vec3(1., .95, .88) * exp(-off * off * 60000. / (1. + along * 6.)) * smoothstep(-.004, .004, side) * exp(-along * 5.) * .8 * (1. - go);
            c += vec3(1.) * exp(-dot(q, q) * 26000.) * 1.5 * (1. - go);
        }
    }
    return c;
}
void main() {
    vec2 uv = screen();
    vec3 ro = vec3(0, 0, 11), rd = ray(uv, ro, vec3(0), 2.2, 0.);
    vec3 c;
    if (uSea > .5) {
        vec3 d = rd; d.yz *= rot(.34 - .1 * uRise); c = sea(normalize(d));
        // three ridges in the haze, kelp on each, the nearest darkest
        for (int i = 0; i < 3; i++) {
            float fi = float(i), size = 1. + fi * .7, x = uv.x + fi * 3.7 + uClock * .006 * (fi + 1.), low = -.50 - fi * .17 - (1. - uRise) * .16 * (fi + 1.);
            float h = low + .13 * fbm(vec3(x * 1.9, fi, 1.)), m = smoothstep(.004, -.004, uv.y - h);
            float d = 5.5 / size, id = floor(x * d);
            for (int k = -1; k <= 1; k++) {
                float n = id + float(k), w = hash(vec3(n, fi, 4.)); if (w < .42) continue;
                float root = (n + .5 + .5 * (hash(vec3(n, fi, 6.)) - .5)) / d, top = (.16 + .34 * w) * size * .72, y = (uv.y - low - .02) / top;
                if (y < 0. || y > 1.) continue;
                float bend = root + (.05 * y * y * sin(uClock * .7 + n + y * 2.6) + .03 * y * sin(y * 9. + n)) * size, off = x - bend;
                float s = y * top * 13. / size + n, side = mod(floor(s), 2.) * 2. - 1., f = fract(s), leaf = .042 * size * sqrt(1. - y * .85);
                float blade = off * side / leaf, up = f - .15 - blade * (.55 + .25 * blade);
                m = max(m, max(smoothstep(.0035 * size, .0015 * size, abs(off)), step(0., blade) * smoothstep(1., .75, blade) * smoothstep(.40, .20, abs(up - .2) / max(.2, 1.1 - blade))));
            }
            vec3 rock = mix(vec3(.030, .085, .092), vec3(.0035, .010, .012), fi * .5) * (.85 + .3 * fbm(vec3(uv * 9., fi)));
            c = mix(c, rock, m);
        }
    } else {
        c = space(normalize(rd + vec3(uClock * .006, .1, 0)));
        vec3 w = vec3(0, -14.6 + 1.1 * uRise, -4.); float R = 12.; vec3 L = normalize(vec3(.35, .10 + .22 * uRise, -1.));
        vec3 oc = w - ro; float s = dot(oc, rd), m = length(oc - rd * s) - R;
        vec3 at = normalize(ro + rd * s - w); float sun = pow(sat(dot(at, normalize(vec3(.28, 1., 0)))), 24.);
        vec3 air = mix(vec3(.20, .36, .62), vec3(1., .66, .42), sun * .8);
        if (m > 0.) c += air * (exp(-m * 8.) * .8 + exp(-m * 2.4) * .06) * (.22 + .75 * sun) * (.4 + .6 * uRise);
        vec2 h = ball(ro, rd, w, R);
        if (h.x > 0.) {
            vec3 p = ro + rd * h.x, n = (p - w) / R; vec3 q = n * rotY(.2) + vec3(0, 0, uClock * .004);
            float land = fbm(q * 7. + fbm(q * 5.)), cl = smoothstep(.46, .72, fbm(q * vec3(11., 11., 16.) + 3.));
            float f = pow(1. - sat(dot(n, -rd)), 3.);
            c = mix(vec3(.003, .008, .022), vec3(.010, .014, .02), smoothstep(.45, .55, land)) + cl * vec3(.012, .014, .018);
            float town = (towns(q, 130.) + towns(q + 2., 210.) * .8 + towns(q + 5., 70.)) * smoothstep(.44, .56, land) * smoothstep(.36, .62, noise(q * 21.));
            c += vec3(1., .62, .26) * town * .8 * (1. - .7 * cl);
            c += air * f * (.18 + .95 * sun) * (.4 + .6 * uRise);
        }
        vec2 sp = vec2(.30, -.40 + .10 * uRise); float d = length(uv - sp);
        c += vec3(1., .8, .55) * uRise * (.0022 / (d * d + .0012)) * .5;
    }
    c += visitors(uv);
    c = withOctopus(c, ro, rd);
    frag = vec4(c, 1);
}
