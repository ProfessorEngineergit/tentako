#version 300 es
precision highp float;
uniform vec3 uEye, uAir, uKey, uRim; // what is far away fades into the air
uniform float uFog;
in vec3 vPos, vNormal, vBlock;
flat in vec4 vColor;
flat in vec3 vSpill;
out vec4 frag;
// two large soft lamps, as in a studio
float lamp(vec3 r, vec3 at, float wide, float soft) { return smoothstep(wide - soft, wide + soft, dot(r, at)); }
void main() {
    vec3 n = normalize(vNormal), v = normalize(uEye - vPos), r = reflect(-v, n);
    float edge = pow(1. - max(dot(n, v), 0.), 5.), far = length(uEye - vPos);
    vec3 k = normalize(uKey), m = normalize(uRim);
    vec3 key = vec3(.62, .74, 1.), rim = vec3(.80, .62, 1.);
    float a = max(dot(n, k) * .8 + .2, 0.), b = max(dot(n, m) * .8 + .2, 0.);
    vec3 base = vColor.rgb;
    vec3 c = base * (key * a * .85 + rim * b * .35 + .05);
    c += base * vSpill * 1.2 + vSpill * .035;
    // the lacquer
    vec3 room = key * (lamp(r, k, .80, .16) * 1.5 + max(dot(r, k), 0.) * .10) + rim * (lamp(r, m, .84, .13) * .9) + uAir * 3.;
    c += room * (.035 + .55 * edge) + vSpill * (.10 + .5 * edge) * .6;
    c += base * vColor.a * (.8 + .2 * max(dot(n, v), 0.));
    frag = vec4(mix(uAir, c, exp(-far * far * uFog)), 1.);
}
