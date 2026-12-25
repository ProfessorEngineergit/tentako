#version 300 es
precision highp float;
uniform vec2 uRes;
uniform float uClock;  // seconds since the start
uniform float uBar;    // bars since the scene began
uniform float uBeat;   // 1 on the beat, falls to 0
uniform float uSea;    // 0 space, 1 deep sea
uniform vec3 uA, uB;   // the look's two lights
uniform sampler2D uGraph; // 53 x 7: height, level, best day
uniform sampler2D uDays;  // 366 x 1: height, in the streak, best day
uniform float uCount;     // days in uDays
uniform vec4 uLang[3];    // colour and share
uniform float uLangs;
in vec2 vUv;
out vec4 frag;

const float TAU = 6.2831853;
float sat(float x) { return clamp(x, 0., 1.); }
mat2 rot(float a) { float c = cos(a), s = sin(a); return mat2(c, -s, s, c); }
mat3 rotY(float a) { float c = cos(a), s = sin(a); return mat3(c, 0, -s, 0, 1, 0, s, 0, c); }
uint mixed(uint x) { x ^= x >> 15; x *= 0x2c1b3c6du; x ^= x >> 12; x *= 0x297a2d39u; return x ^ (x >> 15); }
uint cell(vec3 p) { ivec3 i = ivec3(floor(p)); return mixed(uint(i.x) + mixed(uint(i.y) + mixed(uint(i.z) + 7u))); }
float hash(float n) { return float(mixed(floatBitsToUint(n + 3.)) >> 8) / 16777216.; }
float hash(vec3 p) { return float(cell(p) >> 8) / 16777216.; }
vec3 hash3(vec3 p) { uint h = cell(p); return vec3(h & 1023u, (h >> 10) & 1023u, (h >> 20) & 1023u) / 1023.; }
float noise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * f * (f * (f * 6. - 15.) + 10.);
    return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}
// rounder than noise, -1 to 1
float swell(vec3 p) {
    vec3 i = floor(p), f = p - i, u = f * f * f * (f * (f * 6. - 15.) + 10.);
    float v[8];
    for (int k = 0; k < 8; k++) { vec3 o = vec3(k & 1, (k >> 1) & 1, k >> 2); v[k] = dot(hash3(i + o) * 2. - 1., f - o); }
    return 1.6 * mix(mix(mix(v[0], v[1], u.x), mix(v[2], v[3], u.x), u.y), mix(mix(v[4], v[5], u.x), mix(v[6], v[7], u.x), u.y), u.z);
}
float fbm(vec3 p) {
    float a = .5, s = 0.;
    for (int i = 0; i < 5; i++) { s += a * noise(p); p = p * 2.03 + 11.7; a *= .5; }
    return s;
}
float smin(float a, float b, float k) { float h = max(k - abs(a - b), 0.) / k; return min(a, b) - h * h * k * .25; }
vec3 ray(vec2 uv, vec3 from, vec3 to, float zoom, float roll) {
    vec3 f = normalize(to - from), r = normalize(cross(f, vec3(sin(roll), cos(roll), 0))), u = cross(r, f);
    return normalize(uv.x * r + uv.y * u + zoom * f);
}
vec2 screen() { return (vUv * 2. - 1.) * vec2(uRes.x / uRes.y, 1.); }

const vec3 SUN = vec3(1., .94, .84);

float stars(vec3 d, float scale, float rare, float soft) {
    vec3 q = d * scale, id = floor(q), o = (hash3(id + 7.) - .5) * .6;
    float h = hash(id), r = length(q - id - .5 - o);
    return h < rare ? 0. : exp(-r * r * soft) * (pow(hash(id + 3.), 7.) * 1.6 + .07);
}

// black, as it is out there: a few bright stars, many faint ones and a trace of the milky way
vec3 space(vec3 d) {
    float band = exp(-pow(dot(d, normalize(vec3(.5, .75, .2))) * 3.2, 2.)), dust = fbm(d * 4. + 3.);
    vec3 c = vec3(.0022, .0024, .0032) + vec3(.013, .0115, .0105) * band * smoothstep(.40, .74, dust);
    vec3 tint = mix(vec3(.80, .88, 1.), vec3(1., .88, .74), hash(floor(d * 40.)));
    return c + tint * (stars(d, 46., .984, 170.) + stars(d, 100., .980 - .03 * band, 120.) * .5 + stars(d, 190., .985 - .05 * band, 90.) * .2);
}

vec3 sea(vec3 d) {
    float up = d.y * .5 + .5;
    vec3 c = mix(vec3(.004, .012, .017), vec3(.018, .062, .075), smoothstep(.1, .75, up));
    c = mix(c, vec3(.11, .25, .26), pow(sat(up - .4) * 1.66, 2.6));
    // the light comes down in shafts
    float w = atan(d.x, -d.z + .001) * 5. + .3 * d.y;
    float shaft = sat(swell(vec3(w, uClock * .10, 2.)) + .5 * swell(vec3(w * 2.3, uClock * .14, 7.)) + .1);
    c += vec3(.10, .17, .16) * shaft * shaft * smoothstep(-.35, .8, d.y) * .5;
    // what floats in every real sea
    vec3 q = d + vec3(.012 * sin(uClock * .3), -uClock * .010, 0);
    return c + vec3(.42, .46, .42) * (stars(q, 30., .955, 22.) * .10 + stars(q * rotY(.7), 58., .95, 28.) * .08);
}
// lit windows, seen from far away
float towns(vec3 q, float n) {
    q *= n; vec3 i = floor(q), f = q - i - .5, o = (hash3(i) - .5) * .7; float r = length(f - o);
    return exp(-r * r * 60.) * step(.35, hash(i + 5.)) * (.4 + 1.6 * hash(i + 9.));
}
vec3 sky(vec3 d) { return uSea > .5 ? sea(d) : space(d); }

vec2 ball(vec3 ro, vec3 rd, vec3 c, float r) {
    vec3 o = ro - c; float b = dot(o, rd), q = b * b - dot(o, o) + r * r;
    if (q < 0.) return vec2(-1.);
    q = sqrt(q); return vec2(-b - q, -b + q);
}
