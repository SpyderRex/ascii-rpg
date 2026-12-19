package com.spyderrex.vespertine.engine

/**
 * GLSL sources shared by the Android renderer (prefixed "#version 300 es")
 * and the desktop test harness (prefixed "#version 330").
 */
object Shaders {
    const val ES_HEADER = "#version 300 es\nprecision highp float;\nprecision highp int;\nprecision highp sampler2D;\n"
    const val DESKTOP_HEADER = "#version 330\n"

    // ------------------------------------------------------------------ shared
    private const val COMMON = """
uniform float uTime;
float hash12(vec2 p){ vec3 p3 = fract(vec3(p.xyx) * 0.1031); p3 += dot(p3, p3.yzx + 33.33); return fract((p3.x + p3.y) * p3.z); }
float vnoise(vec2 p){ vec2 i = floor(p); vec2 f = fract(p); f = f*f*(3.0-2.0*f);
  float a = hash12(i), b = hash12(i+vec2(1.0,0.0)), c = hash12(i+vec2(0.0,1.0)), d = hash12(i+vec2(1.0,1.0));
  return mix(mix(a,b,f.x), mix(c,d,f.x), f.y); }
float fbm(vec2 p){ float s = 0.0, a = 0.5; for (int i = 0; i < 4; i++){ s += a*vnoise(p); p *= 2.03; a *= 0.5; } return s; }
mat3 rotY(float a){ float c = cos(a), s = sin(a); return mat3(c,0.0,s, 0.0,1.0,0.0, -s,0.0,c); }
mat3 rotX(float a){ float c = cos(a), s = sin(a); return mat3(1.0,0.0,0.0, 0.0,c,s, 0.0,-s,c); }
"""

    private const val LIGHTING = """
uniform vec3 uCamPos;
uniform vec3 uMoonDir;
uniform vec3 uMoonCol;
uniform vec3 uSkyAmb;
uniform vec3 uGroundAmb;
uniform vec3 uFogCol;
uniform float uFogDensity;
uniform int uLightCount;
uniform vec4 uLightPos[16];
uniform vec4 uLightCol[16];
uniform float uExposure;
uniform sampler2D uShadow;
uniform mat4 uShadowMat;
uniform float uShadowOn;
uniform vec3 uPlayer;
uniform vec3 uFocus2;
uniform float uFocus2On;
uniform float uDread;

float shadowAt(vec3 wp, vec3 n){
  if (uShadowOn < 0.5) return 1.0;
  vec4 s = uShadowMat * vec4(wp + n * 0.06, 1.0);
  vec3 c = s.xyz / s.w * 0.5 + 0.5;
  if (c.x < 0.0 || c.x > 1.0 || c.y < 0.0 || c.y > 1.0 || c.z > 1.0) return 1.0;
  vec2 texel = 1.0 / vec2(textureSize(uShadow, 0));
  float lit = 0.0;
  for (int i = -1; i <= 1; i += 2) for (int j = -1; j <= 1; j += 2) {
    float d = texture(uShadow, c.xy + vec2(float(i), float(j)) * texel * 0.8).r;
    lit += (c.z - 0.003 <= d) ? 1.0 : 0.0;
  }
  return lit * 0.25;
}

vec3 lighting(vec3 albedo, vec3 n, vec3 wp, float emissive){
  float sh = shadowAt(wp, n);
  vec3 c = albedo * mix(uGroundAmb, uSkyAmb, n.y * 0.5 + 0.5);
  c += albedo * uMoonCol * max(dot(n, uMoonDir), 0.0) * sh;
  for (int i = 0; i < 16; i++) {
    if (i >= uLightCount) break;
    vec3 d = uLightPos[i].xyz - wp;
    float r = uLightPos[i].w;
    float dist = length(d);
    float att = 1.0 / (1.0 + dist * dist / (r * r) * 5.0);
    att *= 1.0 - smoothstep(r * 0.9, r * 1.8, dist);
    float ph = uLightCol[i].w;
    float fl = 1.0 + 0.14 * sin(uTime * 12.0 + ph * 7.0) * sin(uTime * 7.3 + ph * 3.1);
    c += albedo * uLightCol[i].rgb * att * fl * (max(dot(n, d / max(dist, 0.001)), 0.0) * 0.8 + 0.2);
  }
  c += albedo * emissive;
  float fd = length(wp - uCamPos);
  float f = exp(-fd * uFogDensity);
  return mix(uFogCol, c, f);
}
// alpha carries distance from the camera so the cell pass can find object outlines
vec4 finish(vec3 c, vec3 wp){ return vec4(vec3(1.0) - exp(-max(c, vec3(0.0)) * uExposure), clamp(length(wp - uCamPos) / 60.0, 0.0, 0.98)); }
"""

    // ------------------------------------------------------------------ primitives
    val PRIM_VS = COMMON + """
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNrm;
layout(location = 2) in vec2 aAux;
layout(location = 3) in vec4 iP0;
layout(location = 4) in vec4 iP1;
layout(location = 5) in vec4 iCol;
layout(location = 6) in vec4 iExt;
uniform int uType;
uniform mat4 uViewProj;
out vec3 vWP; out vec3 vN; out vec4 vCol; out vec4 vExt; out vec3 vLoc;
void main(){
  vec3 wp; vec3 n;
  if (uType == 0) {
    mat3 R = rotY(iP1.w) * rotX(iExt.x);
    wp = iP0.xyz + R * (aPos * iP1.xyz);
    n = normalize(R * (aNrm / max(iP1.xyz, vec3(0.0001))));
  } else if (uType == 1) {
    vec3 A = iP0.xyz; vec3 B = iP1.xyz;
    vec3 ax = B - A; float L = length(ax);
    vec3 w = L > 0.00001 ? ax / L : vec3(0.0, 1.0, 0.0);
    vec3 up = abs(w.y) < 0.99 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
    vec3 u = normalize(cross(up, w)); vec3 v = cross(w, u);
    float r = mix(iP0.w, iP1.w, aAux.x);
    vec3 base = mix(A, B, aAux.x);
    wp = base + (u * aPos.x + v * aPos.y + w * aPos.z) * r;
    n = normalize(u * aNrm.x + v * aNrm.y + w * aNrm.z);
  } else if (uType == 2) {
    mat3 R = rotY(iP1.w) * rotX(iExt.x);
    wp = iP0.xyz + R * (aPos * iP1.xyz);
    n = normalize(R * aNrm);
  } else {
    float th = aAux.x; float ph = aAux.y;
    vec3 c = vec3(cos(th), 0.0, sin(th));
    wp = iP0.xyz + c * (iP1.x + iP1.y * cos(ph)) + vec3(0.0, iP1.y * sin(ph), 0.0);
    n = normalize(c * cos(ph) + vec3(0.0, sin(ph), 0.0));
  }
  float h = max(0.0, wp.y - iExt.w);
  wp.xz += iExt.y * h * h * 0.035 * vec2(sin(uTime * 1.3 + wp.x * 0.7 + wp.z * 0.3), cos(uTime * 1.1 + wp.z * 0.6 + wp.x * 0.2));
  vWP = wp; vN = n; vCol = iCol; vExt = iExt; vLoc = aPos;
  gl_Position = uViewProj * vec4(wp, 1.0);
}
"""

    private const val TEXTURES = """
// procedural surface detail: returns albedo multiplier in .x, extra emissive in .y
vec2 surface(int tex, vec3 wp, vec3 n, inout vec3 albedo){
  vec3 an = abs(n);
  vec2 uv = an.x > an.y && an.x > an.z ? wp.zy : (an.z > an.y ? wp.xy : wp.xz);
  float m = 1.0; float e = 0.0;
  if (tex == 1) {               // brick
    vec2 b = uv * vec2(2.2, 4.4);
    b.x += step(1.0, mod(floor(b.y), 2.0)) * 0.5;
    vec2 f = fract(b);
    float mortar = step(f.x, 0.06) + step(f.y, 0.1);
    m = mortar > 0.0 ? 0.45 : 0.8 + 0.45 * hash12(floor(b)) + 0.25 * vnoise(uv * 14.0);
    float moss = smoothstep(0.55, 0.8, fbm(wp.xz * 0.8 + wp.y * 0.3));
    albedo = mix(albedo, vec3(0.12, 0.2, 0.08), moss * 0.7 * step(wp.y, 1.2));
  } else if (tex == 2) {        // wood planks
    float pl = fract(uv.x * 5.0);
    m = (pl < 0.07 ? 0.35 : 0.85) + 0.35 * vnoise(vec2(uv.x * 5.0, uv.y * 30.0));
  } else if (tex == 3) {        // bark
    m = 0.6 + 0.8 * vnoise(vec2(atan(wp.x, wp.z) * 3.0 + wp.x * 9.0, wp.y * 4.0)) * vnoise(vec2(wp.x * 20.0, wp.y * 2.0));
  } else if (tex == 4) {        // foliage: clumps with dark gaps
    float c = fbm(vec2(atan(wp.x - floor(wp.x) - 0.5, wp.z - floor(wp.z) - 0.5) * 2.5 + wp.y * 1.3, wp.y * 5.0));
    float leaf = vnoise(wp.xz * 22.0 + wp.y * 17.0);
    m = 0.25 + 1.5 * smoothstep(0.35, 0.75, c) * (0.6 + 0.8 * leaf);
  } else if (tex == 5) {        // bone
    m = 0.85 + 0.3 * vnoise(uv * 8.0) - 0.4 * smoothstep(0.48, 0.5, vnoise(uv * 5.0)) * (1.0 - smoothstep(0.5, 0.52, vnoise(uv * 5.0)));
  } else if (tex == 6) {        // wax with drips
    float drip = vnoise(vec2(uv.x * 9.0, 0.0));
    m = 0.85 + 0.25 * vnoise(vec2(uv.x * 9.0, uv.y * 1.5 - drip * 3.0));
    e = 0.06;
  } else if (tex == 7) {        // salt crystal
    m = 0.75 + 0.6 * pow(hash12(floor(uv * 9.0)), 3.0);
    e = 0.05 * pow(hash12(floor(uv * 21.0) + floor(uTime * 2.0)), 20.0) * 30.0;
  } else if (tex == 8) {        // the Belfry's veined black stone
    m = 0.8 + 0.4 * vnoise(uv * 3.0);
    float vein = abs(fbm(vec2(uv.x * 1.6, uv.y * 0.5 - uTime * 0.04)) - 0.5);
    if (vein < 0.018) { albedo = vec3(0.6, 0.55, 0.8); e = 1.6; }
    float rows = fract(uv.y * 1.5);
    m *= rows < 0.04 ? 0.5 : 1.0;
  } else if (tex == 9) {        // cloth with folds
    m = 0.8 + 0.25 * sin(uv.x * 30.0 + vnoise(uv * 4.0) * 6.0) + 0.15 * vnoise(uv * 40.0);
  } else if (tex == 10) {       // metal
    m = 0.8 + 0.3 * vnoise(uv * 25.0);
  } else if (tex == 11) {       // flesh, stitched
    m = 0.85 + 0.25 * vnoise(uv * 12.0);
    float st = abs(fract(uv.x * 3.0 + vnoise(uv * 2.0)) - 0.5);
    if (st < 0.02 && fract(uv.y * 20.0) < 0.5) m = 0.3;
  } else if (tex == 12) {       // roof shingles
    vec2 b = uv * vec2(5.0, 8.0);
    b.x += step(1.0, mod(floor(b.y), 2.0)) * 0.5;
    vec2 f = fract(b);
    m = (f.y < 0.12 ? 0.4 : 0.8 + 0.4 * hash12(floor(b))) * (0.85 + 0.3 * f.y);
  } else if (tex == 13) {       // rock
    m = 0.6 + 0.6 * fbm(uv * 3.0) + 0.2 * sin(wp.y * 9.0 + fbm(uv * 2.0) * 5.0);
  } else if (tex == 14) {       // leaded glass
    vec2 g = fract(uv * vec2(5.0, 6.0));
    m = (g.x < 0.1 || g.y < 0.1) ? 0.2 : 1.0;
  } else {
    m = 0.9 + 0.2 * vnoise(uv * 10.0);
  }
  return vec2(m, e);
}
"""

    val PRIM_FS = COMMON + LIGHTING + TEXTURES + """
in vec3 vWP; in vec3 vN; in vec4 vCol; in vec4 vExt; in vec3 vLoc;
out vec4 fragColor;
bool cutAway(vec3 target, float boost){
  vec3 toP = target - uCamPos;
  float lp = length(toP);
  vec3 dir = toP / lp;
  float along = dot(vWP - uCamPos, dir);
  if (along > 0.3 && along < lp - 0.8) {
    float off = length((vWP - uCamPos) - dir * along);
    float rad = (1.6 + 1.4 * (1.0 - along / lp)) * boost;
    if (off < rad) {
      vec2 sc = floor(gl_FragCoord.xy);
      if (off < rad * 0.8 || mod(sc.x + sc.y, 2.0) < 1.0) return true;
    }
  }
  return false;
}
void main(){
  // see-through when something stands between the camera and the player (and the enemy, in battle)
  if (cutAway(uPlayer + vec3(0.0, 0.9, 0.0), 1.0 + 0.5 * uFocus2On)) discard;
  if (uFocus2On > 0.5 && cutAway(uFocus2, 1.6)) discard;
  vec3 albedo = vCol.rgb;
  vec3 n = normalize(vN);
  vec2 s = surface(int(vExt.z + 0.5), vWP, n, albedo);
  albedo *= s.x;
  vec3 c = lighting(albedo, n, vWP, vCol.a + s.y);
  // rim light keeps silhouettes readable in the dark
  vec3 V = normalize(uCamPos - vWP);
  float rim = pow(1.0 - max(dot(n, V), 0.0), 3.0);
  c += rim * (0.1 * (uSkyAmb * 6.0 + vec3(0.03)) + 0.12 * albedo);
  fragColor = finish(c, vWP);
}
"""

    // ------------------------------------------------------------------ terrain
    val TERRAIN_VS = COMMON + """
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNrm;
layout(location = 2) in vec3 aCol;
layout(location = 3) in float aMat;
uniform mat4 uViewProj;
out vec3 vWP; out vec3 vN; out vec3 vCol; flat out int vMat;
void main(){ vWP = aPos; vN = aNrm; vCol = aCol; vMat = int(aMat + 0.5); gl_Position = uViewProj * vec4(aPos, 1.0); }
"""

    val TERRAIN_FS = COMMON + LIGHTING + """
in vec3 vWP; in vec3 vN; in vec3 vCol; flat in int vMat;
out vec4 fragColor;
void main(){
  vec3 albedo = vCol;
  vec3 n = normalize(vN);
  float emis = 0.0;
  vec2 p = vWP.xz;
  int m = vMat;
  if (m == 4 || m == 9) {         // water: ripples and streaked reflections
    vec3 V = normalize(uCamPos - vWP);
    float rip = vnoise(vec2(p.x * 3.0 + uTime * 0.4, p.y * 9.0 - uTime * 0.6));
    vec3 nn = normalize(vec3((rip - 0.5) * 0.25, 1.0, (vnoise(p * 6.0 + uTime) - 0.5) * 0.25));
    vec3 c = albedo * mix(uGroundAmb, uSkyAmb, 0.8);
    float fres = pow(1.0 - max(dot(V, nn), 0.0), 4.0);
    c += uFogCol * fres * 0.9;
    vec3 R = reflect(-V, nn);
    c += uMoonCol * pow(max(dot(R, uMoonDir), 0.0), 60.0) * 2.0;
    for (int i = 0; i < 16; i++) {
      if (i >= uLightCount) break;
      vec3 L = uLightPos[i].xyz - vWP;
      float d = length(L);
      float sp = pow(max(dot(R, L / d), 0.0), 40.0);
      float streak = smoothstep(0.55, 0.9, vnoise(vec2(p.x * 1.5, p.y * 14.0 + uTime)));
      c += uLightCol[i].rgb * sp * (0.6 + streak * 2.0) * 6.0 / (1.0 + d * d * 0.08);
    }
    float glint = smoothstep(0.82, 0.95, vnoise(vec2(p.x * 2.0 + uTime * 0.3, p.y * 18.0)));
    c += uSkyAmb * glint * 3.0;
    float fd = length(vWP - uCamPos);
    fragColor = finish(mix(uFogCol, c, exp(-fd * uFogDensity)), vWP);
    return;
  }
  if (m == 0) {                        // grass ground
    albedo *= 0.7 + 0.6 * fbm(p * 1.3);
  } else if (m == 2) {                 // marsh with puddles
    float pool = fbm(p * 0.7);
    albedo *= 0.7 + 0.5 * vnoise(p * 4.0);
    if (pool > 0.62) { albedo = vec3(0.03, 0.05, 0.06); emis = 0.02 + 0.05 * smoothstep(0.85, 0.95, vnoise(vec2(p.x * 2.0, p.y * 12.0 + uTime))); }
  } else if (m == 3) {                 // cobbled path
    vec2 c = p * 2.6; vec2 i = floor(c); vec2 f = fract(c) - 0.5;
    float d = max(abs(f.x), abs(f.y));
    albedo *= (d > 0.46 ? 0.8 : 0.85 + 0.35 * hash12(i)) * (0.85 + 0.3 * vnoise(p * 9.0));
  } else if (m == 1) {                 // ash with live embers
    albedo *= 0.7 + 0.6 * vnoise(p * 5.0);
    float em = hash12(floor(p * 7.0));
    if (em > 0.985) { albedo = vec3(1.0, 0.4, 0.1); emis = 0.6 + 0.4 * sin(uTime * 3.0 + em * 50.0); }
  } else if (m == 5) {                 // bone field
    albedo *= 0.7 + 0.5 * vnoise(p * 6.0);
    if (hash12(floor(p * 5.0)) > 0.9) albedo *= 1.6;
  } else if (m == 6) {                 // salt crust with cracks
    float cr = abs(vnoise(p * 2.5) - 0.5);
    albedo *= cr < 0.03 ? 0.35 : 0.9 + 0.2 * vnoise(p * 11.0);
  } else if (m == 7 || m == 10) {      // flagstones
    vec2 c = p * (m == 7 ? 1.0 : 1.5); vec2 f = fract(c);
    float gap = step(f.x, 0.05) + step(f.y, 0.05);
    albedo *= gap > 0.0 ? 0.8 : 0.8 + 0.35 * hash12(floor(c)) + 0.25 * vnoise(p * 7.0);
  } else if (m == 8) {                 // wax floor
    albedo *= 0.85 + 0.3 * vnoise(p * 3.0);
    emis = 0.04;
  } else if (m == 11) {
    albedo = vec3(0.0);
  } else if (m == 12) {
    albedo *= 0.6 + 0.6 * vnoise(p * 4.0);
  }
  if (uDread > 0.6) {
    float vein = abs(fbm(p * 0.6 + uTime * 0.03) - 0.5);
    if (vein < 0.02 * (uDread - 0.6) * 2.5) { albedo = vec3(0.5, 0.0, 0.02); emis = 0.8; }
  }
  fragColor = finish(lighting(albedo, n, vWP, emis), vWP);
}
"""

    // ------------------------------------------------------------------ grass
    val GRASS_VS = COMMON + """
layout(location = 0) in vec2 aBlade;     // x across (-0.5..0.5), y along (0..1)
layout(location = 1) in vec4 iA;         // x, y, z, height
layout(location = 2) in vec4 iB;         // lean angle, phase, shade, colour index
uniform mat4 uViewProj;
uniform vec3 uPlayerPos;
out vec3 vWP; out float vT; out float vShade; flat out int vIdx;
void main(){
  float t = aBlade.y;
  float w = 0.035 * (1.0 - t);
  vec3 side = vec3(cos(iA.w * 13.0 + iB.y), 0.0, sin(iA.w * 13.0 + iB.y));
  vec3 lean = vec3(cos(iB.x), 0.0, sin(iB.x)) * 0.25;
  float wind = sin(uTime * 1.6 + iA.x * 0.5 + iA.z * 0.3 + iB.y) * 0.18 + sin(uTime * 3.1 + iB.y * 2.0) * 0.05;
  vec3 wp = iA.xyz + side * aBlade.x * w * 2.0 + vec3(0.0, iA.w * t, 0.0) + (lean + vec3(wind, 0.0, wind * 0.4)) * iA.w * t * t;
  // flatten around the player as they walk through
  vec2 dp = wp.xz - uPlayerPos.xz;
  float pd = length(dp);
  if (pd < 0.7) { wp.xz += normalize(dp + 0.0001) * (0.7 - pd) * t * 0.8; wp.y -= (0.7 - pd) * t * iA.w * 0.5; }
  vWP = wp; vT = t; vShade = iB.z; vIdx = int(iB.w + 0.5);
  gl_Position = uViewProj * vec4(wp, 1.0);
}
"""

    val GRASS_FS = COMMON + LIGHTING + """
in vec3 vWP; in float vT; in float vShade; flat in int vIdx;
out vec4 fragColor;
void main(){
  vec3 base = vIdx == 0 ? vec3(0.12, 0.26, 0.08) : vIdx == 1 ? vec3(0.16, 0.2, 0.1) : vIdx == 2 ? vec3(0.4, 0.38, 0.28) : vIdx == 3 ? vec3(0.3, 0.28, 0.26) : vec3(0.42, 0.32, 0.16);
  vec3 albedo = base * vShade * (0.35 + 0.95 * vT);
  vec3 c = lighting(albedo, vec3(0.0, 1.0, 0.0), vWP, 0.0);
  fragColor = finish(c, vWP);
}
"""

    // ------------------------------------------------------------------ particles
    val PART_VS = """
layout(location = 0) in vec2 aCorner;
layout(location = 1) in vec4 iPos;       // xyz, size
layout(location = 2) in vec4 iCol;       // rgb, alpha
uniform mat4 uViewProj;
uniform vec3 uCamRight;
uniform vec3 uCamUp;
out vec2 vUV; out vec4 vCol;
void main(){
  vec3 wp = iPos.xyz + (uCamRight * aCorner.x + uCamUp * aCorner.y) * iPos.w;
  vUV = aCorner; vCol = iCol;
  gl_Position = uViewProj * vec4(wp, 1.0);
}
"""

    val PART_FS = """
in vec2 vUV; in vec4 vCol;
uniform float uExposure;
out vec4 fragColor;
void main(){
  float d = length(vUV);
  if (d > 1.0) discard;
  float a = (1.0 - d * d) * vCol.a;
  vec3 c = vec3(1.0) - exp(-vCol.rgb * a * uExposure);
  fragColor = vec4(c, 1.0);
}
"""

    // ------------------------------------------------------------------ shadow depth
    val SHADOW_FS = """
out vec4 fragColor;
void main(){ fragColor = vec4(1.0); }
"""

    // ------------------------------------------------------------------ fullscreen
    val QUAD_VS = """
layout(location = 0) in vec2 aPos;
out vec2 vUV;
void main(){ vUV = aPos * 0.5 + 0.5; gl_Position = vec4(aPos, 0.0, 1.0); }
"""

    /** Picks a glyph for every character cell from 6 region samples. */
    val CELL_FS = """
uniform sampler2D uScene;
uniform vec2 uGrid;
uniform vec4 uGA[64];
uniform vec4 uGB[64];
uniform int uGlyphCount;
uniform float uRamp[16];
uniform int uRampCount;
uniform float uEdgeRel;
uniform float uEdgeAbs;
uniform float uDirExp;
uniform float uGlobalExp;
uniform float uGain;
uniform float uColorGain;
uniform float uBlack;
uniform float uOutline;
out vec4 fragColor;

vec4 region(vec2 cell, vec2 sub){
  vec2 uv = (cell * vec2(2.0, 3.0) + sub + 0.5) / (uGrid * vec2(2.0, 3.0));
  return texture(uScene, uv);
}
float lum(vec3 c){
  float L = dot(c, vec3(0.2126, 0.7152, 0.0722)) * uGain;
  return pow(clamp((L - uBlack) / (1.0 - uBlack), 0.0, 1.0), 0.85);
}
int matchGlyph(float t[6]){
  float best = 1e9; int gi = 0;
  for (int g = 0; g < 64; g++) {
    if (g >= uGlyphCount) break;
    vec4 a = uGA[g]; vec4 b = uGB[g];
    float d = (a.x - t[0]) * (a.x - t[0]) + (a.y - t[1]) * (a.y - t[1]) + (a.z - t[2]) * (a.z - t[2])
            + (a.w - t[3]) * (a.w - t[3]) + (b.x - t[4]) * (b.x - t[4]) + (b.y - t[5]) * (b.y - t[5]);
    if (d < best) { best = d; gi = g; }
  }
  return gi;
}

void main(){
  vec2 cell = floor(gl_FragCoord.xy);
  // component order: L-top, R-top, L-mid, R-mid, L-bot, R-bot ; sub.y counts from the bottom
  vec3 rgb[6];
  float v[6];
  float dep[6];
  float rawMax = 0.0, rawMin = 1.0, mean = 0.0, dmin = 1.0, dmax = 0.0;
  for (int i = 0; i < 6; i++) {
    float sx = float(i - (i / 2) * 2);
    float sy = 2.0 - float(i / 2);
    vec4 s = region(cell, vec2(sx, sy));
    rgb[i] = s.rgb; dep[i] = s.a;
    v[i] = lum(s.rgb);
    rawMax = max(rawMax, v[i]); rawMin = min(rawMin, v[i]); mean += v[i];
    dmin = min(dmin, s.a); dmax = max(dmax, s.a);
  }
  mean /= 6.0;

  // ---- object outlines: a jump in distance inside the cell
  bool edge = uOutline > 0.0 && (dmax - dmin) > 0.022 + 0.09 * dmin;
  float mid = 0.5 * (dmin + dmax);

  vec3 col = vec3(0.0); float ws = 0.0;
  for (int i = 0; i < 6; i++) {
    float w = v[i] + 0.02;
    if (edge) w = dep[i] < mid ? 1.0 : 0.0;   // outline takes the colour of the nearer thing
    col += rgb[i] * w; ws += w;
  }
  col /= max(ws, 0.0001);
  float l = dot(col, vec3(0.2126, 0.7152, 0.0722));
  col = mix(vec3(l), col, 1.3);
  float lc = max(l, 0.0001);
  float target = pow(clamp((lc * uGain - uBlack) / (1.0 - uBlack), 0.0, 1.0), 0.6);
  col *= uColorGain * target / lc;
  if (edge) col = col * (1.0 + 0.55 * uOutline) + vec3(0.06 * uOutline);
  float mxc = max(col.r, max(col.g, col.b));
  if (mxc > 1.0) col /= mxc;
  col = max(col, vec3(0.03));

  float glyph = 0.0;
  if (edge) {
    float t[6];
    for (int i = 0; i < 6; i++) t[i] = dep[i] < mid ? 1.0 : 0.0;
    glyph = uGB[matchGlyph(t)].z;
    if (glyph < 0.5) glyph = 3.0;   // never blank on an outline: use '#'
  } else if (rawMax < 0.04) {
    glyph = 0.0;
  } else if (rawMax - rawMin < uEdgeRel * rawMax || rawMax - rawMin < uEdgeAbs) {
    int ri = int(clamp(floor(mean * float(uRampCount - 1) + 0.5), 0.0, float(uRampCount - 1)));
    glyph = uRamp[ri];
  } else {
    float t[6];
    float mxv = 0.0;
    for (int i = 0; i < 6; i++) {
      float sx = float(i - (i / 2) * 2);
      float sy = 2.0 - float(i / 2);
      float m = v[i];
      m = max(m, lum(region(cell, vec2(sx < 0.5 ? -1.0 : 2.0, sy)).rgb));
      if (i < 2) m = max(m, lum(region(cell, vec2(sx, 3.0)).rgb));
      if (i >= 4) m = max(m, lum(region(cell, vec2(sx, -1.0)).rgb));
      t[i] = m > 0.0001 ? pow(v[i] / m, uDirExp) * m : 0.0;
      mxv = max(mxv, t[i]);
    }
    if (mxv >= 0.02) {
      for (int i = 0; i < 6; i++) t[i] = pow(t[i] / mxv, uGlobalExp) * mxv;
      glyph = uGB[matchGlyph(t)].z;
    }
  }
  fragColor = vec4(col, glyph / 255.0);
}
"""

    /** Draws the glyph atlas into each cell. */
    val ASCII_FS = """
uniform sampler2D uCells;
uniform sampler2D uOverlay;
uniform sampler2D uAtlas;
uniform vec2 uGrid;
uniform vec2 uCellPx;
uniform vec2 uOrigin;
uniform vec2 uAtlasGrid;
uniform vec3 uBg;
uniform float uBacking;
out vec4 fragColor;
void main(){
  vec2 p = gl_FragCoord.xy - uOrigin;
  vec2 cell = floor(p / uCellPx);
  if (cell.x < 0.0 || cell.y < 0.0 || cell.x >= uGrid.x || cell.y >= uGrid.y) { fragColor = vec4(uBg, 1.0); return; }
  vec2 local = fract(p / uCellPx);
  vec4 ov = texelFetch(uOverlay, ivec2(cell), 0);
  vec4 cv = texelFetch(uCells, ivec2(cell), 0);
  float gi; vec3 col;
  // a dim wash of the cell's own colour sits behind every character, so shapes read as solid
  vec3 back = uBg + cv.rgb * uBacking;
  if (ov.a > 0.002) { gi = floor(ov.a * 255.0 + 0.5); col = ov.rgb; back = uBg * 0.5; } else { gi = floor(cv.a * 255.0 + 0.5); col = cv.rgb; }
  float gx = mod(gi, uAtlasGrid.x);
  float gy = floor(gi / uAtlasGrid.x);
  vec2 auv = (vec2(gx, gy) + vec2(local.x, 1.0 - local.y)) / uAtlasGrid;
  float a = texture(uAtlas, auv).r;
  fragColor = vec4(mix(back, col, a), 1.0);
}
"""
}
