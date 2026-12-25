// the year as an architect's model, 53 weeks deep and 7 days wide
uniform vec3 uEye, uAim;
uniform float uGrow;
vec4 day(vec2 c) { return texelFetch(uGraph, ivec2(c.y, c.x), 0); }
float grown(float x) { float t = sat(uGrow * 1.35 - x / 53. + hash(x) * .05 - .02); return 1. - pow(1. - t, 3.) * cos(t * 9.); }
vec3 paint(float level) {
    if (uSea > .5) return level < .5 ? vec3(.17, .18, .17) : level < 1.5 ? vec3(.62, .55, .42) : level < 2.5 ? vec3(.66, .38, .22) : level < 3.5 ? vec3(.58, .20, .11) : vec3(.40, .085, .06);
    return level < .5 ? vec3(.13, .135, .14) : level < 1.5 ? vec3(.33, .75, .38) : level < 2.5 ? vec3(.055, .50, .12) : level < 3.5 ? vec3(.028, .33, .07) : vec3(.013, .16, .042);
}
const float TOP = 7.5;
float tall(vec2 c) { vec4 v = day(c); return (.12 + v.r * 6.4) * grown(c.y); }

// walks from square to square. x is the way, below 0 when nothing is hit
float walk(vec3 o, vec3 d, float far, out vec3 n, out vec2 at) {
    vec3 inv = 1. / d, a = -o * inv, b = (vec3(7, TOP, 53) - o) * inv, lo = min(a, b), hi = max(a, b);
    float t0 = max(max(lo.x, lo.y), max(lo.z, 0.)), t1 = min(min(hi.x, far), min(hi.y, hi.z)), t = t0;
    n = vec3(0, 1, 0); at = vec2(-1);
    if (t1 <= t0) return -1.;
    vec3 p = o + d * (t0 + .0005);
    vec2 c = clamp(floor(p.xz), vec2(0), vec2(6, 52)), go = sign(d.xz), dt = abs(inv.xz), nx = (c + max(go, 0.) - o.xz) * inv.xz;
    for (int i = 0; i < 64; i++) {
        const float m = .10; float h = tall(c);
        if (day(c).a > .5) {
            vec3 u = (vec3(c.x + m, 0, c.y + m) - o) * inv, w = (vec3(c.x + 1. - m, h, c.y + 1. - m) - o) * inv, l = min(u, w), k = max(u, w);
            float e = max(l.x, max(l.y, l.z));
            if (min(k.x, min(k.y, k.z)) > max(e, 0.) && e < far) {
                n = e == l.y ? vec3(0, 1, 0) : e == l.x ? vec3(-go.x, 0, 0) : vec3(0, 0, -go.y); at = c;
                return max(e, 0.);
            }
        }
        if (nx.x < nx.y) { t = nx.x; nx.x += dt.x; c.x += go.x; } else { t = nx.y; nx.y += dt.y; c.y += go.y; }
        if (t > t1 || c.x < 0. || c.x > 6. || c.y < 0. || c.y > 52.) break;
    }
    return -1.;
}

// how much of the sky the neighbours hide
float open(vec3 p, vec3 n) {
    vec2 c = floor(p.xz + n.xz * .3); float s = 0.;
    for (int k = 0; k < 9; k++) {
        vec2 e = c + vec2(k % 3 - 1, k / 3 - 1);
        if (e.x < 0. || e.x > 6. || e.y < 0. || e.y > 52.) continue;
        vec2 q = e + .5 - p.xz; float l = max(length(q), .45);
        if (dot(q, n.xz) < -.1) continue;
        s += sat((tall(e) - p.y) / l * .5) / (1. + l * l * 1.3);
    }
    return exp(-s * 1.15);
}

vec3 look(vec2 uv, float seed) {
    vec3 rd = ray(uv, uEye, uAim, 1.45, 0.), back = sky(rd), o = uEye + vec3(3.5, 0, 0), n, m; vec2 at, no;
    vec3 L = normalize(vec3(-.62, .50, -.45));
    float t = walk(o, rd, 1e4, n, at); vec3 base;
    if (t >= 0.) {
        vec4 v = day(at); base = paint(v.g);
        if (v.b > .5) base = uSea > .5 ? vec3(.85, .82, .74) : vec3(.86, .42, .06);
    } else {
        // the board it stands on
        vec3 a = (vec3(-.5, -.45, -.5) - o) / rd, b = (vec3(7.5, 0, 53.5) - o) / rd, l = min(a, b), k = max(a, b);
        t = max(l.x, max(l.y, l.z));
        if (t < 0. || min(k.x, min(k.y, k.z)) < t) return back;
        n = t == l.y ? vec3(0, 1, 0) : t == l.x ? vec3(-sign(rd.x), 0, 0) : vec3(0, 0, -sign(rd.z));
        base = vec3(.105, .105, .10);
    }
    vec3 p = o + rd * t;
    base *= .93 + .14 * noise(p * vec3(9., 9., 9.));
    float sun = sat(dot(n, L)), free = 0.;
    if (sun > 0.) for (int i = 0; i < 3; i++) {
        vec3 j = hash3(vec3(gl_FragCoord.xy, float(i) * 7. + seed + floor(uClock * 30.))) - .5;
        free += walk(p + n * .012, normalize(L + j * .055), 40., m, no) < 0. ? .3333 : 0.;
    }
    float o2 = open(p, n);
    vec3 fill = mix(vec3(.11, .12, .14), vec3(.12, .17, .18), uSea);
    vec3 c = base * (SUN * 2.6 * sun * free + fill * (1.4 + .8 * n.y) * o2);
    // light thrown back by the board
    c += base * vec3(.10, .09, .07) * (1. - n.y) * exp(-p.y * 1.2) * o2;
    return mix(c, back, uSea * (1. - exp(-t * .016)));
}
void main() {
    vec2 px = 1. / uRes.yy, uv = screen();
    frag = vec4(.5 * (look(uv + px * vec2(.5, .25), 0.) + look(uv - px * vec2(.5, .25), 3.)), 1);
}
