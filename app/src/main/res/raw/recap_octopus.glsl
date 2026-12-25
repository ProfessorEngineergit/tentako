// The octopus, about 5 units tall, looking along +z. In space it wears a helmet.
uniform vec4 uOcto;     // position and size
uniform vec3 uOctoTurn; // pitch, yaw, roll
uniform float uSwim;    // how far the arms trail behind, 0 floating to 1 racing

const float ARM = 3.5;

float arms(vec3 p) {
    float a = atan(p.x, p.z), id = floor(a / TAU * 8. + .5), d = 1e3;
    float side = sign(a - id * TAU / 8.);
    for (int i = 0; i < 2; i++) {
        float k = mod(id + (i == 0 ? 0. : side) + 8., 8.), ang = k * TAU / 8., ph = hash(k + 2.) * TAU;
        vec2 q = vec2(p.x * sin(ang) + p.z * cos(ang), p.x * cos(ang) - p.z * sin(ang));
        float s = clamp(-p.y - .1, 0., ARM), u = s / ARM;
        float t = uClock * mix(1.7, 4.2, uSwim);
        float r = .36 + mix(.95, .28, uSwim) * pow(u, .85) * ARM * .34 + u * mix(.34, .13, uSwim) * sin(s * 1.9 - t + ph);
        // the tips curl outwards
        r += mix(.55, .1, uSwim) * u * u * u * (1. + .5 * sin(t * .6 + ph));
        float w = u * mix(.36, .14, uSwim) * sin(s * 1.55 - t * .8 + ph * 1.7);
        float th = .27 * pow(1. - u * .93, .8);
        vec3 e = vec3(q.x - r, q.y - w, p.y + .1 + s);
        // suckers on the inner side
        float cup = smoothstep(.1, -.9, e.x / th) * (.5 + .5 * cos(s * 15.)) * (1. - u);
        d = min(d, length(e) - th - cup * .035);
    }
    return d;
}

vec2 octopus(vec3 p) {
    float breath = sin(uClock * 2.3) * .035;
    vec3 q = p - vec3(0, 1.12, -.1 - .1 * uSwim);
    q.yz *= rot(-.12);
    vec3 r = vec3(.92 - breath, 1.16 + breath * 1.5 + .16 * uSwim, .95 - breath);
    float k0 = length(q / r), k1 = length(q / (r * r)), head = k0 * (k0 - 1.) / k1;
    float d = smin(head, length(p - vec3(0, .2, .12)) - .66, .42);
    d = smin(d, arms(p), .3);
    vec3 e = vec3(abs(p.x), p.y, p.z);
    d = smin(d, length(e - vec3(.44, .52, .62)) - .27, .16);
    float eye = length(e - vec3(.475, .53, .715)) - .225;
    return eye < d ? vec2(eye, 1.) : vec2(d, 0.);
}

vec3 toOcto(vec3 v) { v.xz *= rot(-uOctoTurn.y); v.yz *= rot(-uOctoTurn.x); v.xy *= rot(-uOctoTurn.z); return v; }

// blends the octopus over what is behind it
vec3 withOctopus(vec3 back, vec3 ro, vec3 rd) {
    float z = uOcto.w;
    if (z <= 0.) return back;
    vec3 o = toOcto(ro - uOcto.xyz) / z, d = toOcto(rd);
    vec2 b = ball(o, d, vec3(0, -.75, 0), 3.55);
    if (b.y < 0.) return back;
    float t = max(b.x, 0.), m = -1.;
    for (int i = 0; i < 84; i++) {
        vec2 h = octopus(o + d * t);
        if (h.x < .0025) { m = h.y; break; }
        t += h.x * .68;
        if (t > b.y) break;
    }
    vec3 key = toOcto(normalize(vec3(-.55, .8, .6))), col = back;
    if (m >= 0.) {
        vec3 p = o + d * t, n = vec3(0);
        for (int i = 0; i < 4; i++) { vec3 e = .5773 * (2. * vec3((((i + 3) >> 1) & 1), ((i >> 1) & 1), (i & 1)) - 1.); n += e * octopus(p + e * .003).x; }
        n = normalize(n);
        float fres = pow(1. - sat(dot(n, -d)), 3.), dif = dot(n, key);
        if (m > .5) {
            vec3 e = vec3(abs(p.x), p.y, p.z) - vec3(.475, .53, .715);
            vec2 g = e.xy - vec2(sign(p.x) * .02 * sin(uClock * .7), .01); float iris = length(g);
            // the pupil lies across, like a real one, and grows in the dark
            float pupil = smoothstep(.012, -.012, length(vec2(g.x, g.y * 1.25)) - .135);
            vec3 c = mix(mix(vec3(.95, .55, .08), vec3(.42, .10, .03), sat(iris * 5.5 - .45)), vec3(.004), pupil);
            c *= .35 + .75 * sat(dif * .6 + .4);
            vec3 r = reflect(d, n);
            col = c + 1.5 * pow(sat(dot(r, key)), 160.) + .03 * fres;
        } else {
            float low = smoothstep(.8, -3.4, p.y), grain = noise(p * 38.), blot = fbm(p * 2.6 + 2.);
            vec3 skin = mix(vec3(.56, .135, .062), vec3(.46, .085, .055), low);
            skin = mix(skin, vec3(.70, .27, .14), smoothstep(.46, .66, blot) * .6);
            skin = mix(skin, vec3(.30, .05, .035), smoothstep(.62, .72, noise(p * 9.)) * .45 * smoothstep(-1.5, .8, p.y));
            skin *= .86 + .28 * grain;
            float ao = sat(octopus(p + n * .25).x / .25) * .75 + .25, shade = 1., s = .06;
            for (int i = 0; i < 14; i++) { float h = octopus(p + n * .02 + key * s).x; shade = min(shade, 7. * h / s); s += clamp(h, .06, .3); if (shade < .01) break; }
            shade = sat(shade);
            // skin lets a little light through where it turns away
            float lit = sat(dif) * shade, soft = sat(dif * .6 + .4) * (.4 + .6 * shade);
            col = skin * (SUN * (1.9 * lit) + vec3(.75, .30, .2) * soft * .35) + skin * (uA * .5 * (.6 - .4 * n.y) + .05) * ao;
            vec3 r = reflect(d, n);
            col += SUN * .07 * pow(sat(dot(r, key)), 12.) * shade;
            col += uA * .22 * fres * ao;
        }
    }
    if (uSea < .5) {
        vec3 c = vec3(0, 1.02, .0); float R = 1.62;
        vec2 g = ball(o, d, c, R);
        float neck = (-.36 - o.y) / d.y;
        if (g.x > 0. && (m < 0. || g.x < t)) {
            vec3 p = o + d * g.x;
            if (p.y > -.3) {
                vec3 n = (p - c) / R;
                // clean glass is hardly there: an edge and one window
                float f = pow(1. - sat(dot(n, -d)), 5.);
                col = col * (1. - .35 * f) + vec3(.20, .22, .24) * f * (.35 + .65 * sat(dot(n, key) + .3));
                vec3 w = normalize(vec3(-.52, .62, .58)), side = normalize(cross(w, vec3(0, 1, 0))), top = cross(side, w);
                vec2 q = vec2(dot(n, side), dot(n, top));
                col += vec3(.16) * smoothstep(.15, .12, abs(q.x)) * smoothstep(.10, .07, abs(q.y)) * smoothstep(.008, .016, abs(q.x)) * step(0., dot(n, w));
            }
        }
        // the collar it sits on
        float tt = max(b.x, 0.);
        for (int i = 0; i < 40; i++) {
            vec3 p = o + d * tt; vec2 q = vec2(length(p.xz) - .98, p.y + .33);
            float h = length(max(abs(q) - vec2(.1, .1), 0.)) - .05;
            if (h < .003) {
                if (m >= 0. && tt > t + .02) break;
                vec3 n = normalize(vec3(p.xz / length(p.xz) * sign(q.x) * smoothstep(.04, .12, abs(q.x)), sign(q.y) * smoothstep(.04, .12, abs(q.y)))).xzy;
                float a = atan(p.x, p.z), worn = .8 + .3 * fbm(p * 5.);
                vec3 paint = mix(vec3(.62, .60, .55), vec3(.60, .16, .05), smoothstep(.055, .045, abs(p.y + .33)));
                paint *= worn * (1. - .6 * smoothstep(.985, .995, cos(a * 10.)));
                col = paint * (SUN * 1.5 * sat(dot(n, key)) + .06 + uA * .25 * sat(.5 - .5 * n.y));
                break;
            }
            tt += h * .9;
            if (tt > b.y) break;
        }
    }
    return col;
}
