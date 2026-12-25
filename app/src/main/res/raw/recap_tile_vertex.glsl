#version 300 es
precision highp float;
layout(location = 0) in vec3 aCorner; // which corner of the block
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec3 iPos;
layout(location = 3) in vec3 iMove;   // the way it goes while the shutter is open
layout(location = 4) in vec3 iSize;
layout(location = 5) in vec4 iTurn;
layout(location = 6) in vec4 iColor;  // and how much it glows
layout(location = 7) in vec3 iSpill;  // light from the blocks around it
uniform vec3 uEye, uRight, uUp, uAhead;
uniform vec4 uLens; // zoom, focus, shift of the lens
uniform vec2 uShift; // within the pixel
uniform float uAspect, uMoment;
out vec3 vPos, vNormal, vBlock;
flat out vec4 vColor;
flat out vec3 vSpill;
vec3 turn(vec4 q, vec3 v) { return v + 2. * cross(q.xyz, cross(q.xyz, v) + q.w * v); }
void main() {
    float edge = min(min(iSize.x, iSize.y), iSize.z) * .15;
    vBlock = aCorner;
    vNormal = turn(iTurn, aNormal);
    vPos = iPos + iMove * uMoment + turn(iTurn, aCorner * (iSize * .5 - edge) + aNormal * edge);
    vColor = iColor; vSpill = iSpill;
    vec3 d = vPos - uEye; float x = dot(d, uRight), y = dot(d, uUp), z = dot(d, uAhead);
    vec2 p = vec2(x, y) - uLens.zw * (1. - z / uLens.y);
    gl_Position = vec4(p.x * uLens.x / uAspect + uShift.x * z, p.y * uLens.x + uShift.y * z, z * 1.00133 - .40027, z);
}
