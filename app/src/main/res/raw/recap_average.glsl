#version 300 es
precision highp float;
uniform sampler2D uTex;
uniform float uPart;
in vec2 vUv;
out vec4 frag;
void main() { frag = vec4(min(texture(uTex, vUv).rgb, vec3(24.)) * uPart, 1.); }
