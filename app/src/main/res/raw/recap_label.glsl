#version 300 es
precision highp float;
uniform sampler2D uTex;
uniform vec4 uInk;     // colour and opacity
uniform vec4 uShow;    // left, bottom, right, top of the part that shows
in vec2 vUv;
out vec4 frag;
void main() {
    vec4 c = texture(uTex, vec2(vUv.x, 1. - vUv.y));
    vec2 s = smoothstep(uShow.xy - .02, uShow.xy + .02, vUv) * smoothstep(uShow.zw + .02, uShow.zw - .02, vUv);
    c *= s.x * s.y;
    c.rgb *= uInk.rgb;
    frag = c * uInk.a;
}
