// every day of the year around the moon, or as the spines of a sea urchin
uniform float uTilt, uSpin, uShow, uMark, uFlare, uZoom;

vec3 body(vec3 n, vec3 v, vec3 L) {
    vec3 q = n * rotY(uClock * .05); float e = .01;
    if (uSea > .5) {
        // rows of small knobs, from pole to pole
        float a = atan(q.x, q.z) / TAU * 20., b = asin(clamp(q.y, -1., 1.)) * 9.; vec2 g = vec2(fract(a) - .5, fract(b) - .5) * vec2(sqrt(max(1. - q.y * q.y, .01)) * 1.2, 1.);
        float r = length(g), knob = smoothstep(.34, .08, r); vec3 side = normalize(cross(vec3(0, 1, 0), n) + 1e-4), up = cross(n, side);
        vec3 nn = normalize(n + (side * g.x + up * g.y) * 1.9 * smoothstep(.36, .2, r) * smoothstep(.02, .1, r));
        vec3 s = mix(vec3(.13, .05, .07), vec3(.52, .34, .32), knob) * (.8 + .4 * noise(q * 40.));
        return s * (SUN * 1.8 * sat(dot(nn, L)) + vec3(.05, .09, .10) * (1.2 + n.y));
    }
    // craters of three sizes
    float h[4];
    for (int i = 0; i < 4; i++) {
        vec3 p = q + (i == 1 ? vec3(e, 0, 0) : i == 2 ? vec3(0, e, 0) : i == 3 ? vec3(0, 0, e) : vec3(0)); float k = fbm(p * 5.) * .5, z = 2.6;
        for (int o = 0; o < 3; o++) {
            vec3 c = p * z, id = floor(c); float near = 9.;
            for (int m = 0; m < 8; m++) { vec3 w = floor(c - .5) + vec3(m & 1, (m >> 1) & 1, m >> 2); near = min(near, length(c - w - .5 - (hash3(w + float(o) * 9.) - .5) * .5) / (.16 + .26 * hash(w + 4.))); }
            k += (smoothstep(1., .55, near) * -.75 + exp(-pow((near - 1.) * 4., 2.)) * .22) / z * 1.3; z *= 2.3;
        }
        h[i] = k;
    }
    vec3 nn = normalize(n * rotY(0.) - (vec3(h[1], h[2], h[3]) - h[0]) / e * .085);
    float mare = smoothstep(.44, .62, fbm(q * 1.9 + 8.));
    vec3 s = mix(vec3(.42, .41, .39), vec3(.19, .19, .19), mare) * (.85 + .3 * noise(q * 28.));
    return s * SUN * 2.2 * sat(dot(nn, L)) * smoothstep(-.03, .1, dot(n, L)) + s * .012;
}
void main() {
    vec2 uv = screen() * uZoom;
    vec3 ro = vec3(0, 7.2 * sin(uTilt), 7.2 * cos(uTilt)), rd = ray(uv, ro, vec3(0), 1.9, 0.);
    vec3 L = normalize(vec3(-.75, .55, .35)), c = sky(ray(screen(), vec3(0, .3, 4.), vec3(0), 1.9, 0.));
    const float R = 1.08;
    vec2 b = ball(ro, rd, vec3(0), R);
    float t = -ro.y / rd.y; vec3 p = ro + rd * t;
    float r = length(p.xz), a = atan(p.x, -p.z) + uSpin, x = fract(a / TAU + 1.) * uCount, i = floor(x);
    if (b.x > 0.) { vec3 n = (ro + rd * b.x) / R; c = mix(c, body(n, -rd, L), smoothstep(0., .06, dot(n, -rd))); }
    if (r > 1.25 && (b.x < 0. || t < b.x)) {
        vec4 v = texelFetch(uDays, ivec2(int(i), 0), 0);
        float shown = smoothstep(i - 4., i + 10., uShow * (uCount + 14.)), len = (.05 + 1.45 * v.r) * shown, ang = abs(fract(x) - .5), fw = fwidth(x);
        // spines get thinner towards the end
        float half_ = .33 * mix(1., mix(1., .45, uSea), sat((r - 1.34) / max(len, .05)));
        float slit = mix(smoothstep(half_ + fw * .7, half_ - fw * .7, ang), .62, sat(fw * 1.2 - .4));
        float body = smoothstep(1.32, 1.335, r) * smoothstep(1.34 + len, 1.325 + len, r);
        vec3 g = mix(vec3(.62, .60, .55), vec3(.50, .33, .34), uSea);
        g = mix(g * (1. - .62 * uMark), vec3(.86, .40, .10), v.g * uMark);
        g = mix(g * (1. - .5 * uFlare), vec3(.86, .40, .10), v.b * max(uFlare, uMark));
        // the ball throws its shadow over them
        float sun = ball(p, L, vec3(0), R).y > 0. ? .10 : 1.;
        g *= SUN * (.92 * sun + .06) * (.86 + .28 * smoothstep(.5, -.5, (fract(x) - .5) * 2.));
        c = mix(c, g, body * slit);
    }
    frag = vec4(c, 1);
}
