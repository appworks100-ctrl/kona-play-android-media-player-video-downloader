package com.kona.mediadownloader

/*
 * GLSL ES 3.0 shaders of the "Cosmic Horizon" visualizer (CosmicHorizonGlView). Taken from the owner's
 * Cosmic-Horizon v1.0 (three.js) and run directly on OpenGL ES, without any library.
 * The view adds the version line, ConeNebulaV2Shaders.PRE and (where noted) COMMON in front of each one.
 * The full-screen triangle and the bloom blur are the ones of ConeNebulaV2Shaders.
 */
internal object CosmicHorizonShaders {
    /** Colour regions and floor waves, shared by BACK_F and STREAK_V. */
    const val COMMON = """uniform mat3  uCam;        // camera -> world
uniform vec2  uShip;       // lateral position, height
uniform float uFocal;      // in half short sides
uniform float uTravel;     // wrapped to WORLD_PERIOD
uniform float uTime;
uniform float uBass, uMid, uHigh, uBeat, uEnergy;
uniform mat3  uHue;        // app theme tint of the blue / violet light; the gold keeps its colour
uniform float uMood;       // -1..1, slow palette drift around the reference look
uniform sampler2D uNoise, uWave;
const float FLOOR = 1.45;
const float CEIL = 2.7;

vec3 skyColor(float az, float n){
  vec3 blue = vec3(0.10, 0.34, 1.00), violet = vec3(0.42, 0.20, 1.00), rose = vec3(1.00, 0.26, 0.62), teal = vec3(0.08, 0.62, 0.95);
  float s = az * 1.1 + (n - 0.5) * 1.5 + uMood * 0.35;
  vec3 c = mix(blue, violet, smoothstep(-0.45, 0.25, s));
  c = mix(c, rose, smoothstep(0.20, 1.0, s));
  return max(uHue * mix(c, teal, smoothstep(-0.55, -1.25, s) * 0.6), 0.0);
}
vec3 goldColor(float n){
  vec3 deep = vec3(0.90, 0.30, 0.035), gold = vec3(1.00, 0.50, 0.075), pale = vec3(1.00, 0.76, 0.40);
  vec3 c = mix(mix(deep, gold, smoothstep(0.2, 0.55, n)), pale, smoothstep(0.55, 0.95, n));
  return mix(c, c * vec3(1.05, 0.72, 0.95), max(uMood, 0.0) * 0.5);
}
// recent bass, travelling from the horizon (newest) to the ship (oldest)
float wave(float dist, float h){
  float q = pow(clamp(h / dist, 0.0, 1.0), 0.55);
  return texture(uWave, vec2(q * 0.94 + 0.02, 0.5)).r * 1.5 * smoothstep(1.0, 0.75, q);
}
"""

    /** Sky, golden plane, spectrum line and glow (after COMMON). */
    const val BACK_F = """uniform sampler2D uStars, uSpectrum;
uniform vec2  uRes;
uniform float uBlurZ;      // distance flown during the virtual shutter
uniform float uGlow, uDust, uOut;
out vec4 fragColor;

const float STRETCH = 6.0;   // stars are drawn out along the flight axis

struct Plane { vec2 P; vec2 gx; vec2 gy; float dist; };

// ray / horizontal plane hit with exact screen-space derivatives
Plane hit(vec3 d, vec3 dx, vec3 dy, float h){
  Plane r;
  float iy = 1.0 / d.y;
  r.P = d.xz * h * iy;
  r.gx = (dx.xz - d.xz * iy * dx.y) * h * iy;
  r.gy = (dy.xz - d.xz * iy * dy.y) * h * iy;
  r.dist = length(r.P);
  return r;
}
// k: scale in 1/256ths, so the lookup is exactly periodic over WORLD_PERIOD
vec4 starTex(Plane r, float k, vec2 off){
  vec2 s = vec2(k / 256.0, k / 256.0 / STRETCH);
  vec2 uv = (r.P + vec2(uShip.x, uTravel)) * s + off;
  vec2 gx = r.gx * s, gy = r.gy * s;
  // motion blur: add the distance flown to the pixel footprint (as covariance),
  // then sample along the principal axes; bounded so 16x filtering covers it
  float b = uBlurZ * s.y;
  float xx = gx.x * gx.x + gy.x * gy.x, xy = gx.x * gx.y + gy.x * gy.y, yy = gx.y * gx.y + gy.y * gy.y + b * b;
  float mid = 0.5 * (xx + yy), dif = sqrt(max(0.25 * (xx - yy) * (xx - yy) + xy * xy, 1e-20));
  float big = mid + dif, sml = max(mid - dif, big / 144.0);
  vec2 ax = abs(xy) > 1e-12 ? normalize(vec2(xy, big - xx)) : (xx > yy ? vec2(1.0, 0.0) : vec2(0.0, 1.0));
  return textureGrad(uStars, uv, ax * sqrt(big), vec2(-ax.y, ax.x) * sqrt(sml));
}
vec4 noiseTex(Plane r, vec2 k, vec2 off){
  vec2 s = k / 1536.0;
  return textureGrad(uNoise, (r.P + vec2(uShip.x, uTravel)) * s + off, r.gx * s, r.gy * s);
}

void main(){
  float m = 0.5 * min(uRes.x, uRes.y);
  vec2 p = (gl_FragCoord.xy - 0.5 * uRes) / m;
  vec3 d = uCam * vec3(p, uFocal);
  vec3 dx = uCam[0] / m, dy = uCam[1] / m;
  float hl = length(d.xz);
  float az = atan(d.x, d.z);
  float e = d.y / hl + 0.010 * az * az;        // the horizon bends slightly, like a planet's edge
  d.y = e * hl;
  vec2 g = vec2(az, e) * uFocal;                // screen-like coordinates centred on the glow
  vec3 col = vec3(0.0);

  if (e > 0.0004){
    // ------------------------------------------------------------- sky
    float h = CEIL - uShip.y;
    Plane A = hit(d, dx, dy, h);
    vec4 n1 = noiseTex(A, vec2(66.0, 20.0), vec2(0.0));
    vec4 n2 = noiseTex(A, vec2(190.0, 48.0), vec2(0.31, 0.17) + vec2(uTime * 0.004, 0.0));
    float cloud = smoothstep(0.38, 0.86, n1.r * 0.62 + n2.g * 0.38 + (uMid - 0.35) * 0.16);
    float side = smoothstep(0.05, 0.75, abs(az));
    float low = exp(-e * 2.3);                  // nebulae gather toward the horizon
    vec3 tint = skyColor(az, n1.g);
    float neb = cloud * low * (0.30 + 0.9 * side) * (0.35 + 0.9 * n2.b);
    col += tint * neb * (0.10 + 0.28 * uMid);
    col += tint * low * low * 0.030 + vec3(0.0010, 0.0010, 0.0035);

    float dense = 0.22 + 1.7 * cloud * (0.35 + low);
    float shimmer = 0.55 + 0.9 * noiseTex(A, vec2(900.0, 260.0), vec2(uTime * 0.05, uTime * 0.031)).b;
    float spark = 0.55 + 1.7 * uHigh * shimmer;
    vec3 white = vec3(0.86, 0.90, 1.0);
    vec4 s1 = starTex(A, 36.0, vec2(0.0));
    vec4 s2 = starTex(hit(d, dx, dy, h * 1.9), 25.0, vec2(0.37, 0.61));
    vec4 s3 = starTex(hit(d, dx, dy, h * 3.6), 14.0, vec2(0.71, 0.23));
    vec3 c1 = mix(tint, white, 0.25), c2 = mix(skyColor(az, n2.r), white, 0.35);
    col += c1 * (s1.r * 0.55 * dense + s1.g * 1.5 * spark + s1.b * 3.6 * spark + s1.a * 0.55 * spark) * uDust;
    col += c2 * (s2.r * 0.45 * dense + s2.g * 1.2 * spark + s2.b * 3.0 * spark + s2.a * 0.4 * spark) * uDust;
    col += mix(c2, white, 0.4) * (s3.r * 0.30 + s3.g * 0.8 * spark + s3.b * 1.8 * spark) * uDust;
  } else if (e < -0.0004){
    // ------------------------------------------------------------- golden plane
    float h = FLOOR + uShip.y;
    Plane A = hit(d, dx, dy, -h);
    float w = wave(A.dist, h);
    vec4 n1 = noiseTex(A, vec2(84.0, 22.0), vec2(0.13, 0.4));
    vec4 n2 = noiseTex(A, vec2(260.0, 40.0), vec2(0.57, 0.09));
    float fibre = noiseTex(A, vec2(150.0, 30.0), vec2(0.2, 0.7)).a;
    float x = A.P.x + (n1.g - 0.5) * 3.0;
    float lane = smoothstep(0.6, 5.5, abs(x));                       // dark lane under the ship
    float swath = smoothstep(0.36, 0.80, n1.r * 0.65 + n2.r * 0.35);
    float far = exp(e * uFocal * 3.6);
    float body = (0.16 + swath) * (0.10 + 0.90 * lane) * (0.18 + far);
    vec3 gold = goldColor(n1.g * 0.6 + n2.b * 0.4);
    col += gold * body * (0.05 + 0.75 * fibre * fibre) * (0.45 + 0.30 * uEnergy);
    vec4 s1 = starTex(A, 44.0, vec2(0.21, 0.45));
    vec4 s2 = starTex(hit(d, dx, dy, -h * 1.7), 28.0, vec2(0.83, 0.12));
    float dust = (0.20 + 1.5 * swath) * (0.20 + 0.8 * lane);
    vec3 pale = mix(gold, vec3(1.0, 0.88, 0.70), 0.35);
    float hi = 0.6 + 0.8 * uHigh;
    vec3 grains = pale * (s1.r * 0.9 * dust + s1.g * 1.7 * hi + s1.b * 3.2 * hi + s1.a * 0.4)
                + gold * (s2.r * 0.7 * dust + s2.g * 1.1 * hi + s2.b * 2.0 * hi);
    col += grains * uDust;
    // bass waves light the dust they pass through
    col *= 0.75 + 1.9 * w;
    col += gold * w * (0.02 + 0.20 * fibre * fibre) * (0.25 + 0.75 * lane + 0.4 * swath);
    col += vec3(0.55, 0.40, 0.42) * exp(e * uFocal * 9.0) * 0.09;    // haze under the horizon
  }

  col *= smoothstep(0.0, 1.6, abs(g.y) * m);     // no hard seam between the two worlds

  // --------------------------------------------------------------- horizon line = spectrum
  float azMax = atan(0.5 * uRes.x / m / uFocal);
  float u = clamp(abs(az) / azMax, 0.0, 1.0);
  float du = 1.3 / 64.0;
  float sp = 0.4 * texture(uSpectrum, vec2(u, 0.5)).r + 0.3 * (texture(uSpectrum, vec2(u - du, 0.5)).r + texture(uSpectrum, vec2(u + du, 0.5)).r);
  sp *= 1.5;
  float rise = 0.004 + 0.20 * sp;
  vec3 ice = mix(vec3(0.01, 0.24, 1.0), vec3(0.08, 0.52, 1.0), clamp(sp, 0.0, 1.0));
  ice = max(uHue * mix(ice, vec3(0.62, 0.45, 1.0), 0.35 * smoothstep(-0.2, 1.0, uMood)), 0.0);
  float yy = g.y;
  float curtain = yy > 0.0 ? smoothstep(rise, rise * 0.15, yy) * (0.25 + 0.75 * yy / rise) : 0.0;
  float ray = 0.6 + 0.8 * texture(uNoise, vec2(az * 1.7, uTime * 0.02)).a;
  col += ice * curtain * ray * (0.12 + 0.75 * sp);
  float edge = (yy - rise) / 0.0042;
  col += mix(ice, vec3(0.5, 0.85, 1.0), 0.25) * (exp(-edge * edge) + 0.22 * exp(-abs(edge) * 0.28)) * (0.12 + 1.5 * sp);
  float band = (yy + 0.006) / 0.0085;
  col += ice * (exp(-band * band) * 1.25 + exp(-abs(yy) / 0.035) * 0.22) * (0.8 + 0.5 * uBass) * smoothstep(0.05, 0.5, abs(g.x) + 0.12);

  // --------------------------------------------------------------- glow on the horizon
  float size = uGlow * (0.66 + 0.12 * uBass + 0.40 * uBeat);
  float power = uGlow * (0.62 + 0.12 * uBass + 0.42 * uBeat);
  float below = step(yy, 0.0);
  vec2 q1 = vec2(g.x / (0.21 * size), yy / (size * mix(0.016, 0.050, below)));
  vec2 q2 = vec2(g.x / (0.62 * size), yy / (size * mix(0.042, 0.140, below)));
  vec2 q3 = vec2(g.x / (1.10 * size), yy / (size * 0.42));
  col += vec3(1.0, 0.93, 0.84) * exp(-dot(q1, q1)) * 3.2 * power;
  col += mix(vec3(0.55, 0.62, 1.0), vec3(1.0, 0.66, 0.30), below) * exp(-length(q2) * 1.6) * mix(0.40, 0.80, below) * power;
  col += mix(vec3(0.24, 0.22, 0.75), vec3(0.75, 0.40, 0.22), below) * exp(-length(q3) * 2.4) * 0.13 * power;

  // reflected star with lens lines, just under the horizon
  vec3 fc = vec3(0.0, -0.17 / uFocal, 1.0) * uCam;
  vec2 f = p - fc.xy / fc.z * uFocal;
  vec2 hx = normalize(vec2(uCam[0].x, uCam[1].x));     // the horizon's direction on screen
  f = vec2(dot(f, hx), dot(f, vec2(-hx.y, hx.x)));
  float star = 0.55 + 0.35 * uBass + 0.8 * uBeat;
  vec3 lilac = max(uHue * vec3(0.86, 0.74, 1.0), 0.0);
  float r2 = dot(f, f);
  col += lilac * star * (exp(-r2 / 0.00035) * 3.0 + 0.0009 / (r2 + 0.0016) * 0.45);
  col += lilac * star * exp(-abs(f.y) / 0.0022) * (0.10 + 0.55 / (1.0 + 30.0 * f.x * f.x));
  col += lilac * star * exp(-abs(f.x) / 0.0024) * 0.45 * exp(-abs(f.y) * 4.5);

  // two violet beacons far above the horizon
  vec2 b1 = g - vec2(-0.05, 0.44), b2 = g - vec2(0.055, 0.215);
  float tw = 0.55 + 1.5 * uHigh;
  vec3 orchid = max(uHue * vec3(0.72, 0.36, 1.0), 0.0);
  float r1 = dot(b1, b1); r2 = dot(b2, b2);
  col += (vec3(1.0, 0.9, 1.0) * exp(-r1 / 0.00030) * 2.6 + orchid * (exp(-r1 / 0.0016) * 0.8 + 0.0007 / (r1 + 0.0022))) * tw;
  col += (vec3(1.0, 0.85, 1.0) * exp(-r2 / 0.00010) * 1.8 + orchid * 0.00026 / (r2 + 0.0010)) * tw;

  fragColor = vec4(min(col, vec3(60.0)) * uOut, 1.0);
}
"""

    /** Star, dust and mote streaks (after COMMON). Positions are a pure function of seed and distance flown. */
    const val STREAK_V = """layout(location = 0) in vec2 aCorner;
layout(location = 1) in vec4 aA;         // x, height, z, random
layout(location = 2) in vec3 aB;         // size, brightness, hue
uniform vec2  uRes;
uniform float uOut;
uniform float uLen, uLayerTravel, uTrail, uKind;   // kind: 0 sky, 1 floor, 2 passing motes
out vec3 vColor;
out vec2 vLocal;
out vec2 vShape;

vec2 project(vec3 w){ vec3 c = w * uCam; return c.xy * uFocal / max(c.z, 0.02); }

void main(){
  float m = 0.5 * min(uRes.x, uRes.y);
  float z = mod(aA.z - uLayerTravel, uLen);
  float wz = z + uTravel;
  vec4 n = texture(uNoise, vec2(aA.x * 66.0, wz * 20.0) / 1536.0);
  vec3 w = vec3(aA.x - uShip.x, 0.0, z + 0.05);
  float fade = smoothstep(uLen, uLen * 0.65, z) * smoothstep(0.15, 1.4, z);
  float az = atan(w.x, w.z);
  float tw = 0.5 + 0.5 * sin(uTime * (1.0 + 4.0 * aA.w) + aA.w * 91.0);
  float len = 0.05 + aB.x * 5.0 + uTrail;
  float glow;
  vec3 col;
  if (uKind < 0.5){
    w.y = CEIL * (0.8 + aA.y * aA.y * 3.2) - uShip.y;
    col = mix(skyColor(az, n.g + (aB.z - 0.5) * 0.5), vec3(0.95, 0.94, 1.0), 0.25 + 0.3 * step(0.8, aB.z));
    glow = (0.25 + 1.5 * smoothstep(0.35, 0.75, n.r)) * (0.5 + (0.5 + 2.2 * uHigh) * tw);
  } else if (uKind < 1.5){
    float h = FLOOR + uShip.y;
    float dist = length(w.xz);
    float wv = wave(dist, h);
    w.y = -h + aA.y * (0.10 + 0.25 * n.b) + wv * (0.10 + 0.30 * aA.w);
    col = mix(goldColor(aB.z), vec3(1.0, 0.9, 0.75), 0.25);
    glow = (0.3 + 1.6 * smoothstep(0.35, 0.75, n.r)) * (0.2 + 0.8 * smoothstep(0.5, 4.5, abs(aA.x))) * (0.8 + 2.6 * wv + 0.8 * uHigh * tw);
  } else {
    w.y = aA.y - uShip.y;
    float up = smoothstep(-0.4, 0.4, aA.y);
    col = mix(goldColor(aB.z), skyColor(az, aB.z), up);
    glow = (0.35 + 1.2 * uEnergy) * smoothstep(0.35, 1.0, length(w.xy));   // keep the window clear
  }
  vec3 tail = w; tail.z += len;
  if (w.z < 0.12) w.z = 0.12;
  vec2 A = project(w) * m, B = project(tail) * m;
  vec2 axis = A - B;
  float L = length(axis);
  axis = L > 0.001 ? axis / L : vec2(1.0, 0.0);
  float Lmax = 0.55 * m;
  if (L > Lmax){ A = B + axis * Lmax; L = Lmax; }
  float dist = length(w);
  float rad = aB.x * uFocal * m / dist;
  float px = m / 540.0;
  float R = clamp(rad, 0.75 * max(px, 0.7), 5.0 * px);
  // energy conservation: sub-pixel and stretched streaks get dimmer, not smaller
  float energy = min(1.0, (rad * rad) / (R * R)) * (R * 2.0 + 10.0 * px) / (R * 2.0 + 10.0 * px + 0.35 * L);
  vColor = uOut * col * aB.y * glow * fade * energy;
  float pad = R * 2.6;
  vec2 side = vec2(-axis.y, axis.x);
  float along = mix(-pad, L + pad, aCorner.x), across = aCorner.y * pad;
  vLocal = vec2(along, across);
  vShape = vec2(L, R);
  vec2 P = B + axis * along + side * across;
  gl_Position = vec4(P / (0.5 * uRes), 0.0, 1.0);
  if (dot(vColor, vec3(1.0)) < 0.002 * uOut) gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
}
"""

    /** One streak. */
    const val STREAK_F = """in vec3 vColor; in vec2 vLocal; in vec2 vShape;
out vec4 fragColor;
void main(){
  float a = vLocal.x - clamp(vLocal.x, 0.0, vShape.x);
  float r2 = (a * a + vLocal.y * vLocal.y) / (vShape.y * vShape.y);
  float taper = mix(0.35, 1.0, clamp(vLocal.x / max(vShape.x, 1.0), 0.0, 1.0));
  fragColor = vec4(vColor * taper * (exp(-r2 * 1.6) + 0.12 * exp(-r2 * 0.45)), 1.0);
}
"""

    /** Bloom: sum of the five sizes. */
    const val COMBINE_F = """in vec2 vUv;
uniform sampler2D b0, b1, b2, b3, b4;
uniform float uStrength, uRadius;
out vec4 fragColor;
float k(float f){ return mix(f, 1.2 - f, uRadius); }
void main(){
  fragColor = vec4(uStrength * (k(1.0) * texture(b0, vUv).rgb + k(0.8) * texture(b1, vUv).rgb
    + k(0.6) * texture(b2, vUv).rgb + k(0.4) * texture(b3, vUv).rgb + k(0.2) * texture(b4, vUv).rgb), 1.0);
}
"""

    /** Bloom + colour grade. */
    const val FINAL_F = """uniform sampler2D tDiffuse, tBloom;
uniform float uExposure, uSat, uVignette, uCA, uIn, uHuePreserve, uContrast, uVibrance;
uniform vec2 uRes;
in vec2 vUv;
out vec4 fragColor;

// Stephen Hill's ACES fit (sRGB -> AP1 -> RRT+ODT -> sRGB)
vec3 RRTAndODTFit(vec3 v){
  vec3 a = v * (v + 0.0245786) - 0.000090537;
  vec3 b = v * (0.983729 * v + 0.4329510) + 0.238081;
  return a / b;
}
vec3 acesFitted(vec3 c){
  const mat3 IN  = mat3(0.59719, 0.07600, 0.02840, 0.35458, 0.90834, 0.13383, 0.04823, 0.01566, 0.83777);
  const mat3 OUT = mat3(1.60475, -0.10208, -0.00327, -0.53108, 1.10813, -0.07276, -0.07367, -0.00605, 1.07602);
  return clamp(OUT * RRTAndODTFit(IN * c), 0.0, 1.0);
}
vec3 toSRGB(vec3 c){
  return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c));
}
float ign(vec2 p){ return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))); }

void main(){
  vec2 d = vUv - 0.5;
  vec2 asp = uRes / min(uRes.x, uRes.y);
  float r = length(d * asp);
  vec3 c;
  c.r = texture(tDiffuse, 0.5 + d * (1.0 + uCA * r)).r;
  c.g = texture(tDiffuse, vUv).g;
  c.b = texture(tDiffuse, 0.5 + d * (1.0 - uCA * r)).b;
  c += texture(tBloom, vUv).rgb;
  c = max(c * uIn * uExposure, 0.0);

  // gentle filmic: blend per-channel ACES with a hue-preserving version
  vec3 a = acesFitted(c);
  float L = dot(c, vec3(0.2126, 0.7152, 0.0722));
  float La = acesFitted(vec3(L)).g;
  vec3 b = c * (La / max(L, 1e-5));
  b = b / max(1.0, max(b.r, max(b.g, b.b)));
  c = mix(a, b, uHuePreserve);

  // split tone: indigo shadows, faintly warm highlights
  float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
  c += vec3(0.001, 0.001, 0.005) * (1.0 - smoothstep(0.0, 0.25, l));
  c *= mix(vec3(1.0), vec3(1.02, 1.0, 0.97), smoothstep(0.45, 0.9, l));
  c = max(mix(vec3(l), c, uSat), 0.0);
  // vibrance: lift saturation most where colour is still muted
  float mx = max(c.r, max(c.g, c.b)), mn = min(c.r, min(c.g, c.b));
  float satNow = (mx - mn) / max(mx, 1e-4);
  c = max(mix(vec3(dot(c, vec3(0.2126, 0.7152, 0.0722))), c, 1.0 + uVibrance * (1.0 - satNow)), 0.0);
  c *= mix(1.0, smoothstep(1.55, 0.2, r), uVignette);
  c = toSRGB(clamp(c, 0.0, 1.0));
  c = mix(c, c * c * (3.0 - 2.0 * c), uContrast);   // S-curve in display space
  c += (ign(gl_FragCoord.xy) - 0.5) / 255.0;   // static dither: no banding, no flicker
  fragColor = vec4(c, 1.0);
}
"""
}
