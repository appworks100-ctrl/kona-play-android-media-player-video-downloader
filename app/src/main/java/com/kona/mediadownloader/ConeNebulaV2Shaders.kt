package com.kona.mediadownloader

/*
 * GLSL ES 3.0 shaders of the "Cone Nebula" visualizer (ConeNebulaV2GlView). Taken from the owner's
 * Cone-Nebula-Visualizer v2.2 (three.js) and run directly on OpenGL ES, without any library.
 * The view adds the "#version 300 es" line, PRE and (where noted) COMMON in front of each one.
 */
internal object ConeNebulaV2Shaders {
    /** Precision header of every shader. */
    const val PRE = """precision highp float;
precision highp int;
precision highp sampler2D;
precision highp sampler3D;
"""

    /** Flight space, palette and projection shared by GAS, PARTICLE_* and RIBBON_V. */
    const val COMMON = """#define TAU 6.28318530718
const float WORLD_PERIOD = 1600.0;

uniform vec4  uPathA;     // tunnel centre-line amplitudes
uniform float uTwist;     // radians of twist per world unit ahead of the camera
uniform float uRot;       // accumulated rotational flow (radians)
uniform float uShear;     // differential (spiral) rotation -- vortex phase
uniform float uFunnel;    // 0..1 how strongly the tunnel narrows toward a singularity
uniform float uFunnelLen; // depth scale of the funnel
uniform vec2  uLook;      // camera look offset (vanishing point drift)
uniform float uRoll;      // camera roll
uniform float uFocal;     // focal length (1 = 90 deg across the short side)
uniform float uCamZ;      // camera world depth, wrapped to [0, WORLD_PERIOD)
uniform float uOut;       // HDR pre-scale: 1 on float targets, < 1 on 8-bit fallback targets

// Planar morph: the flight space blends from a tunnel (gas on a cylinder) to
// planes -- two parallel sheets at +-uPlaneGap, or, with a gap of 0, a single
// sheet through the flight path that reads as a band of light across the
// whole screen. uPlaneAngle tilts the sheets' normal in the tunnel frame.
uniform float uPlanar;      // 0 tunnel .. 1 planes
uniform float uPlaneGap;    // half distance between the two sheets (0 = one sheet)
uniform float uPlaneAngle;  // sheet normal angle (radians)
uniform float uPlaneOffset; // sheet offset along its normal

// Noise space is a rotated copy of world space. Flying straight along the
// tile's z axis would repeat the gas every tile (a visible rhythmic pulse at
// speed). Instead the flight axis maps onto the lattice vector (152, 98, 390)
// per world period -- the gas never repeats within a period, yet the period
// still wraps exactly (lookups use scale factors 1, 0.5 and 3, all of which
// keep that vector whole). The cross-section axes form an orthonormal basis
// with it, so features are rotated, never sheared.
const vec3 NOISE_ZDIR = vec3(152.0, 98.0, 390.0) / WORLD_PERIOD;   // |.| = 0.26868 per unit
const vec3 NOISE_X = vec3(0.54187496, -0.84045912, 0.0);
const vec3 NOISE_Y = vec3(0.76246659, 0.49159030, -0.42069428);
vec3 noiseSpace(vec2 xy, float scaleXY, float z){
  return (NOISE_X * xy.x + NOISE_Y * xy.y) * scaleXY + z * NOISE_ZDIR;
}

// ---- depth of field (shared by every sprite layer; the panel overrides these)
uniform float uBokehSize;     // circle-of-confusion multiplier (1 = phase aperture)
uniform float uBokehOpacity;  // brightness of defocused (bokeh) sprites
uniform float uBokehCap;      // max disc radius as a fraction of half the short side
uniform vec2  uBokehNear;     // near-plane fade: 0 at .x, fully visible from .y (world units)
uniform float uBokehCeil;     // brightness ceiling of a disc: kept under the bloom threshold

// Circle of confusion (radius, px) for a sprite at depth d, capped so that
// foreground discs can never become oversized circles.
float cocRadius(float d, float aperture, float focus, float halfMin, float extraPx){
  float coc = aperture * uBokehSize * abs(1.0 / d - 1.0 / focus) * halfMin * 0.5 + extraPx * uBokehSize;
  return min(coc, uBokehCap * uBokehSize * halfMin);
}

// Soft bokeh profile for a normalised radius (0 centre, 1 rim): a smooth bump
// whose slope reaches zero at the rim -- no hard edge, no bright ring.
float bokehProfile(float dist){
  float q = clamp(1.0 - dist * dist, 0.0, 1.0);
  return q * q * (1.0 - 0.2 * dist);
}

vec2 rotA(vec2 v, float a){ float c = cos(a), s = sin(a); return vec2(c * v.x - s * v.y, s * v.x + c * v.y); }

// Centre-line of the tunnel. Frequencies are whole harmonics of WORLD_PERIOD.
vec2 tunnelPath(float z){
  float k = TAU / WORLD_PERIOD;
  return vec2(sin(z * k * 11.0) * uPathA.x + sin(z * k * 27.0 + 1.3) * uPathA.y,
              cos(z * k * 8.0) * uPathA.z + sin(z * k * 21.0 + 0.7) * uPathA.w);
}

// Radius scale with depth ahead: the tunnel narrows into a far singularity.
float funnelScale(float d){
  float q = d / uFunnelLen;
  return mix(1.0, 0.16 + 0.84 / (1.0 + q * q), uFunnel);
}

// Differential rotation: inner gas is rotated further than outer gas, which
// shears clouds into spiral arms. Bounded, so it never winds up over time.
float shearAngle(float r){ return uShear / (r + 0.35); }

// Fold a tunnel-frame point onto the plane(s) (continuous, so ribbons never
// jump between the two sheets): the normal component collapses toward +-gap,
// the in-plane component spreads wider.
vec2 planarFold(vec2 tf, float fs){
  vec2 n = vec2(cos(uPlaneAngle), sin(uPlaneAngle));
  vec2 tg = vec2(-n.y, n.x);
  float yn = dot(tf, n), xt = dot(tf, tg);
  float side = clamp(yn * 3.0, -1.0, 1.0);
  float ynP = side * uPlaneGap * fs + yn * 0.08 + uPlaneOffset * fs;
  return mix(tf, n * ynP + tg * xt * 1.8, uPlanar);
}

// Tunnel-frame polar point (theta, rad) at depth d ahead -> camera space.
vec3 tunnelToCam(float theta, float rad, float d){
  float fs = funnelScale(d);
  float re = rad * fs;
  float a = theta + shearAngle(re);
  vec2 tf = vec2(cos(a), sin(a)) * re;
  if (uPlanar > 0.001) tf = planarFold(tf, fs);
  vec2 xy = rotA(tf, d * uTwist + uRot) + (tunnelPath(uCamZ + d) - tunnelPath(uCamZ));
  return vec3(xy, d);
}

// Camera space -> screen position in units of half the short screen side.
vec2 projectCam(vec3 c){
  return rotA((c.xy / c.z - uLook) * uFocal, uRoll);
}

uniform float uVivid;      // look: 0 = soft cinematic, 1 = vivid (reference-like electric colours)

// Palettes, linear RGB. t is ping-ponged so it never wraps through green.
// soft:  cyan -> indigo blue -> muted violet -> rose-magenta -> stardust gold
// vivid: electric cyan -> electric blue -> violet -> hot magenta -> fire orange
vec3 paletteSoft(float t){
  t = 1.0 - abs(1.0 - mod(t, 2.0));
  const vec3 c0 = vec3(0.030, 0.480, 0.760);   // cyan
  const vec3 c1 = vec3(0.090, 0.190, 0.720);   // indigo blue
  const vec3 c2 = vec3(0.330, 0.160, 0.620);   // muted violet
  const vec3 c3 = vec3(0.800, 0.150, 0.420);   // rose-magenta
  const vec3 c4 = vec3(1.000, 0.600, 0.250);   // stardust gold
  vec3 c = mix(c0, c1, smoothstep(0.00, 0.25, t));
  c = mix(c, c2, smoothstep(0.25, 0.47, t));
  c = mix(c, c3, smoothstep(0.47, 0.72, t));
  c = mix(c, c4, smoothstep(0.72, 1.00, t));
  return c;
}
vec3 paletteVivid(float t){
  t = 1.0 - abs(1.0 - mod(t, 2.0));
  const vec3 c0 = vec3(0.000, 0.620, 1.000);   // electric cyan
  const vec3 c1 = vec3(0.040, 0.160, 1.000);   // electric blue
  const vec3 c2 = vec3(0.420, 0.060, 1.000);   // violet
  const vec3 c3 = vec3(1.000, 0.050, 0.480);   // hot magenta
  const vec3 c4 = vec3(1.000, 0.380, 0.020);   // fire orange
  vec3 c = mix(c0, c1, smoothstep(0.00, 0.25, t));
  c = mix(c, c2, smoothstep(0.25, 0.47, t));
  c = mix(c, c3, smoothstep(0.47, 0.72, t));
  c = mix(c, c4, smoothstep(0.72, 1.00, t));
  return c;
}
vec3 palette(float t){ return mix(paletteSoft(t), paletteVivid(t), uVivid); }

// Vivid look: pull a hue toward two poles -- electric blue/cyan (cool) or fire
// orange (warm) -- chosen by a 0..1 zone value, keeping some of the phase's
// own hue. This gives the warm-cool contrast of the reference instead of an
// average that lands in violet.
float vividHue(float h, float zone, float phaseHueC){
  float pole = mix(0.14, 0.97, zone) + (phaseHueC - 0.45) * 0.25;
  return mix(h, pole, 0.6 * uVivid);
}

// Interleaved gradient noise: a well-distributed per-pixel jitter that
// temporal accumulation resolves into smooth gradients.
float ign(vec2 p){ return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))); }
"""

    /** Full-screen triangle, no vertex buffer. */
    const val FULL_V = """out vec2 vUv;
void main(){
  vec2 q = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
  vUv = q;
  gl_Position = vec4(q * 2.0 - 1.0, 0.0, 1.0);
}
"""

    /** One slice of the tileable 3D noise volume. */
    const val NOISE_F = """uniform float uLayer;
uniform float uSize;

uvec3 pcg3d(uvec3 v){
  v = v * 1664525u + 1013904223u;
  v.x += v.y * v.z; v.y += v.z * v.x; v.z += v.x * v.y;
  v ^= v >> 16u;
  v.x += v.y * v.z; v.y += v.z * v.x; v.z += v.x * v.y;
  return v;
}
vec3 rnd3(ivec3 c, uint seed){
  uvec3 h = pcg3d(uvec3(c) + uvec3(seed * 747796405u, seed * 2891336453u, seed * 277803737u));
  return vec3(h) * (1.0 / 4294967295.0);
}
ivec3 wrapc(ivec3 c, int P){ return ((c % P) + P) % P; }

float gcorner(ivec3 i, ivec3 o, vec3 f, int P, uint seed){
  vec3 g = normalize(rnd3(wrapc(i + o, P), seed) * 2.0 - 1.0 + 1e-4);
  return dot(g, f - vec3(o));
}
// periodic gradient noise, roughly in [-0.85, 0.85]
float gnoise(vec3 x, int P, uint seed){
  ivec3 i = ivec3(floor(x));
  vec3 f = fract(x);
  vec3 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
  float n000 = gcorner(i, ivec3(0,0,0), f, P, seed);
  float n100 = gcorner(i, ivec3(1,0,0), f, P, seed);
  float n010 = gcorner(i, ivec3(0,1,0), f, P, seed);
  float n110 = gcorner(i, ivec3(1,1,0), f, P, seed);
  float n001 = gcorner(i, ivec3(0,0,1), f, P, seed);
  float n101 = gcorner(i, ivec3(1,0,1), f, P, seed);
  float n011 = gcorner(i, ivec3(0,1,1), f, P, seed);
  float n111 = gcorner(i, ivec3(1,1,1), f, P, seed);
  return mix(mix(mix(n000, n100, u.x), mix(n010, n110, u.x), u.y),
             mix(mix(n001, n101, u.x), mix(n011, n111, u.x), u.y), u.z);
}
// periodic cellular F1 distance
float cellular(vec3 x, int P, uint seed){
  ivec3 i = ivec3(floor(x));
  vec3 f = fract(x);
  float d = 8.0;
  for (int z = -1; z <= 1; z++)
  for (int y = -1; y <= 1; y++)
  for (int xx = -1; xx <= 1; xx++){
    ivec3 o = ivec3(xx, y, z);
    vec3 fp = vec3(o) + rnd3(wrapc(i + o, P), seed);
    d = min(d, dot(fp - f, fp - f));
  }
  return sqrt(d);
}
out vec4 fragColor;
void main(){
  vec3 u = vec3(gl_FragCoord.xy, uLayer + 0.5) / uSize;   // 0..1 across the tile

  float r = gnoise(u * 4.0, 4, 1u) + 0.5 * gnoise(u * 8.0, 8, 5u) + 0.25 * gnoise(u * 16.0, 16, 9u);
  r /= 1.75;
  float g = gnoise(u * 8.0, 8, 2u);
  float b = gnoise(u * 8.0, 8, 3u);
  float w = 0.625 * cellular(u * 4.0, 4, 4u) + 0.25 * cellular(u * 8.0, 8, 6u) + 0.125 * cellular(u * 16.0, 16, 8u);
  float billow = 1.0 - w;

  fragColor = vec4(
    clamp(r * 1.55 + 0.5, 0.0, 1.0),
    clamp(g * 1.30 + 0.5, 0.0, 1.0),
    clamp(b * 1.30 + 0.5, 0.0, 1.0),
    clamp((billow - 0.15) * 1.45, 0.0, 1.0));
}
"""

    /** Volumetric gas (needs COMMON). */
    const val GAS_F = """uniform sampler3D uNoise;
uniform vec2  uRes;
uniform int   uSteps;
uniform float uShadow;     // quality flag: self-shadow fetch
uniform float uFrame;

uniform float uFlowZ;      // inflow offset along the axis (vortex), wrapped
uniform vec3  uD0, uD1, uD2; // evolution drifts per lookup, wrapped to [0,1)

uniform float uRadius, uShell, uDensity, uThr, uKnee, uXY;
uniform float uWarpAmt, uDetail, uWisp, uDust, uBand, uBandPhase;
uniform float uHueC, uHueS, uHueR, uCoreGold;
uniform float uLight, uFog, uGlow, uPulse, uNear;
uniform float uVeins;      // luminous vein filaments (vivid look)
uniform float uSpectrum;   // hue gradient across a sheet's thickness (spectrum band)
uniform float uSideHue;    // hue offset between the two parallel sheets
uniform vec3  uLightCol;

in vec2 vUv;

const float NEAR = 0.30;
const float FAR  = 60.0;
const float LIGHT_DEPTH = 58.0;
const float SZ = 0.26868;   // noise units per world unit along the axis, |NOISE_ZDIR|

vec4 N(vec3 p, float lod){ return textureLod(uNoise, p, lod); }

out vec4 fragColor;
void main(){
  vec2 p = (gl_FragCoord.xy - 0.5 * uRes) / (0.5 * min(uRes.x, uRes.y));
  vec2 u = rotA(p, -uRoll) / uFocal + uLook;      // inverse of projectCam()
  vec3 rd = normalize(vec3(u, 1.0));
  float pixA = 2.0 / (min(uRes.x, uRes.y) * uFocal); // angular pixel size

  vec2 camPath = tunnelPath(uCamZ);
  // spatio-temporal jitter: IGN in space, golden-ratio (R1) sequence in time,
  // so every pixel cycles through stratified step offsets frame after frame
  float jit = fract(ign(gl_FragCoord.xy) + uFrame * 0.61803398875);
  float ratio = pow(FAR / NEAR, 1.0 / float(uSteps));

  vec3 col = vec3(0.0);
  float T = 1.0;
  const vec3 farTint = vec3(0.060, 0.055, 0.230);

  for (int i = 0; i < 128; i++){
    if (i >= uSteps) break;
    float t  = NEAR * pow(ratio, float(i) + jit);
    float dt = t * (ratio - 1.0);
    float d  = t * rd.z;                       // depth ahead of the camera
    float zW = uCamZ + d;

    vec2 txy = rd.xy * t - (tunnelPath(zW) - camPath);
    float r  = length(txy);
    float fs = funnelScale(d);
    float R  = uRadius * fs;
    float W  = uShell * fs;

    // into the twisting tunnel frame
    vec2 tf  = rotA(txy, -(d * uTwist + uRot));

    // envelopes (no fetch): distance to the gas surface blends from the
    // cylinder (r - R) to the plane(s) (|y'| - gap); same for the inner wisps
    vec2 pn = vec2(cos(uPlaneAngle), sin(uPlaneAngle));
    float yp = dot(tf, pn) - uPlaneOffset * fs;
    float gap = uPlaneGap * fs;
    float dist = mix(r - R, abs(yp) - gap, uPlanar);
    float x  = dist / W;
    float nearK = smoothstep(0.2 * uNear, uNear, d);   // keep the lens clear: clouds sit at mid-distance
    float env = exp(-x * x) * nearK;
    float xi = mix(r - R * 0.52, abs(yp) - gap * 0.52, uPlanar) / (W * 0.45);
    float envIn = exp(-xi * xi) * uWisp * nearK;
    if (env * uDensity + envIn + env * uDust < 0.004) continue;   // empty space skip

    // sheared, normalised by the funnel
    vec2 tfs = rotA(tf, -shearAngle(r)) / fs;
    vec3 Q = noiseSpace(tfs, uXY, zW + uFlowZ);

    // band-limited sampling: mip level from this sample's footprint (lateral
    // pixel cone and step length), in texels of the 128^3 volume
    // (the vivid look prefilters less: crisper detail, the accumulator cleans up)
    float footN = max(t * pixA * uXY, dt * SZ * mix(0.45, 0.36, uVivid)) * 128.0;
    float lodB = log2(max(footN, 1.0));

    // domain warp (also carries the large-scale colour zones in .r)
    vec4 Wn = N(Q * 0.5 + uD1, lodB - 1.0);
    vec3 wv = vec3(Wn.g, Wn.b, Wn.r) - 0.5;
    vec3 Qw = Q + wv * uWarpAmt;

    vec4 B  = N(Qw + uD0, lodB);
    float lodD = lodB + 1.585;
    float lod = 1.0 - smoothstep(1.0, 3.2, lodD);       // 1 = detail fully resolved
    vec4 Dt = N(Q * 3.0 + wv * (uWarpAmt * 2.0) + uD2, lodD);

    float cloudF = mix(B.r, B.a, 0.42) + (Dt.r - 0.5) * 0.42 * uDetail * mix(1.0, 1.5, uVivid);
    // a filtered field has less variance: ease threshold toward the mean and
    // widen the knee with LOD so distant gas becomes soft haze, not nothing
    float lv = clamp(lodB * 0.25, 0.0, 1.0);
    // vivid: crisper cloud edges (narrower knee) at the same coverage -- the
    // threshold moves up by half the knee reduction, so each cloud's 50 %
    // point stays put; distant haze is also kept thinner
    float kneeV = uKnee * mix(1.0, 0.68, uVivid);
    float thrE = mix(uThr + (uKnee - kneeV) * 0.5, mix(0.43, 0.53, uVivid), lv);
    float kneeE = kneeV * (1.0 + 2.0 * lv);
    float soft = smoothstep(thrE, thrE + kneeE, cloudF);
    soft *= soft * (1.6 - 0.6 * soft);                // deeper voids, still a soft edge

    // helical energy bands wrapping the flight path (corridor phase)
    float bandBoost = 1.0;
    if (uBand > 0.001){
      float ang = atan(tfs.y, tfs.x);
      float ph = 3.0 * ang - zW * (TAU * 96.0 / WORLD_PERIOD) + (Wn.r - 0.5) * 3.2 + uBandPhase;
      float bnd = 0.5 + 0.5 * cos(ph);
      bandBoost = mix(1.0, 0.12 + 2.4 * bnd * bnd * bnd, uBand);
    }

    float dens = env * soft * uDensity * bandBoost;

    // fine wisps on the inner shell: thin ridges of the detail field; ridges
    // widen and dim with distance so they never shimmer
    float ridge = 1.0 - abs(Dt.g * 2.0 - 1.0);
    float wisp = pow(ridge, 7.0) * smoothstep(0.40, 0.64, B.r) * envIn * lod;

    // luminous veins: thin ridge sheets of the detail field inside the gas.
    // Seen edge-on they read as bright electric filaments; they fade with
    // LOD so they never shimmer at a distance
    float vr = 1.0 - abs(Dt.b * 2.0 - 1.0);
    float vein = uVeins > 0.001 ? pow(vr, 12.0) * smoothstep(0.34, 0.62, cloudF) * env * lod * uVeins : 0.0;

    // dark dust lanes: absorb, never emit
    float dust = smoothstep(0.60, 0.80, B.b) * env * uDust;

    // soft self-shadowing toward the tunnel axis (where the light is)
    float lit = 1.0;
    if (uShadow > 0.5 && dens > 0.003){
      vec2 inward = -normalize(tfs + 1e-4) * (0.38 / fs);
      vec4 S = N(Qw + noiseSpace(inward, uXY, 0.0) + uD0, lodB + 0.5);
      float sh = smoothstep(thrE, thrE + kneeE, mix(S.r, S.a, 0.42));
      lit = exp(-sh * env * uDensity * 2.4);
    }

    // colour: palette zones, radial hue drift, warm luminous cores
    float rn = r / max(R, 1e-3);
    // distinct colour regions; the vivid look uses sharper zone borders and
    // less per-sample hue noise, so each stream keeps one pure colour
    float zone = smoothstep(mix(0.30, 0.40, uVivid), mix(0.70, 0.60, uVivid), Wn.r);
    float hue = uHueC + uHueS * (zone - 0.5) * 2.0 + uHueR * (rn - 1.0) + (B.g - 0.5) * mix(0.3, 0.12, uVivid);
    // planes: a spectral gradient across each sheet's thickness, and a
    // different hue family on each of the two sheets
    hue += uPlanar * (uSpectrum * clamp((abs(yp) - gap) / (W * 1.4), -1.0, 1.0) * 0.45 + uSideHue * sign(yp));
    hue = vividHue(hue, zone, uHueC);
    vec3 c = palette(hue);
    float coreMix = smoothstep(0.55, 1.0, soft * cloudF * 1.35) * uCoreGold;
    c = mix(c, mix(vec3(1.0, 0.80, 0.56), vec3(1.0, 0.93, 0.86), uVivid), coreMix * mix(0.55, 0.7, uVivid));   // vivid: white-hot cores
    vec3 cw = palette(uHueC - 0.25 + Dt.b * 0.5);         // wisps: cooler, iridescent

    float fogT = 1.0 - exp(-t * uFog);
    // silver lining: thin, lit gas at cloud edges glows brighter than the
    // buried interior -- luminous rims without hard edges
    float rimG = lit * (1.0 - soft) * soft * 4.0;
    vec3 hot = mix(palette(hue + 0.08), vec3(1.0), 0.35);  // veins burn hotter than their stream
    vec3 emis = c * dens * (0.2 + 0.8 * lit + 0.9 * rimG) * (1.0 + 0.8 * coreMix) + cw * wisp * 1.6 + hot * vein * 3.0;
    emis = mix(emis, farTint * (dens + wisp) * 0.6, fogT * mix(0.65, 0.35, uVivid));

    // in-scattering from the far central light
    float ld2 = r * r + (LIGHT_DEPTH - d) * (LIGHT_DEPTH - d);
    emis += uLightCol * (dens + wisp * 0.5) * uLight * (0.3 + 0.7 * lit) * 22.0 / (1.0 + ld2 * 0.02);

    // the tunnel dissolves into the distance instead of ending as a visible ring
    float farK = smoothstep(FAR, FAR * 0.4, t);
    col += T * emis * dt * uGlow * (1.0 + 0.35 * uPulse) * exp(-t * uFog * 0.5) * farK;
    // vivid: the front layer occludes more, so colours stay pure instead of averaging to grey
    T   *= exp(-(dens * mix(1.05, 1.7, uVivid) + wisp * 0.15 + dust * 0.9) * dt);
    if (T < 0.02) break;
  }

  if (!(dot(col, vec3(1.0)) + T < 65000.0)) { col = vec3(0.0); T = 1.0; }   // NaN/Inf firewall
  fragColor = vec4(col * uOut, T);
}
"""

    /** Temporal accumulation. */
    const val ACCUM_F = """uniform sampler2D uCur;
uniform sampler2D uPrev;
uniform vec2  uRes;
uniform float uHist;
uniform float uApproach;  // how far the gas came toward the camera since last frame
uniform float uShellR;    // tunnel shell radius (analytic depth estimate)
uniform float uDRot;
uniform float uLoose;     // 0..1 at high speed: relax the clamp -> exponential shutter (motion blur)
uniform float uTent;      // how much of the tent prefilter new samples get (soft look: more)
uniform vec4  uCamCur;   // roll, focal, look.xy
uniform vec4  uCamPrev;
in vec2 vUv;
vec2 rotA(vec2 v, float a){ float c = cos(a), s = sin(a); return vec2(c * v.x - s * v.y, s * v.x + c * v.y); }
out vec4 fragColor;
void main(){
  // 3x3 neighbourhood of the new (jittered) frame
  vec2 px = 1.0 / uRes;
  vec4 c0 = texture(uCur, vUv);
  vec4 e1 = texture(uCur, vUv + vec2(px.x, 0.0));
  vec4 e2 = texture(uCur, vUv - vec2(px.x, 0.0));
  vec4 e3 = texture(uCur, vUv + vec2(0.0, px.y));
  vec4 e4 = texture(uCur, vUv - vec2(0.0, px.y));
  vec4 k1 = texture(uCur, vUv + px);
  vec4 k2 = texture(uCur, vUv - px);
  vec4 k3 = texture(uCur, vUv + vec2(px.x, -px.y));
  vec4 k4 = texture(uCur, vUv + vec2(-px.x, px.y));
  // history is clamped to the raw min/max box (keeps detail, stops ghosts)...
  vec4 lo = min(min(min(c0, e1), min(e2, e3)), min(min(e4, k1), min(k2, min(k3, k4))));
  vec4 hi = max(max(max(c0, e1), max(e2, e3)), max(max(e4, k1), max(k2, max(k3, k4))));
  vec4 ext = (hi - lo) * uLoose * 1.5;
  lo -= ext; hi += ext;
  // ...while new samples enter through a 1-2-1 tent, which cancels the
  // 2-pixel jitter pattern exactly
  vec4 cur = mix(c0, (c0 * 4.0 + (e1 + e2 + e3 + e4) * 2.0 + (k1 + k2 + k3 + k4)) / 16.0, uTent);

  float m = 0.5 * min(uRes.x, uRes.y);
  vec2 p = (vUv - 0.5) * uRes / m;
  vec2 u = rotA(p, -uCamCur.x) / uCamCur.y + uCamCur.zw;
  // per-pixel depth: a ray at angle |u| from the axis meets the gas shell at
  // about R / |u|, so edge pixels (near walls) reproject with strong parallax
  // and centre pixels (far gas) barely move
  float dEst = clamp(uShellR / max(length(u), 0.04), 0.8, 60.0);
  float zoom = clamp(dEst / max(dEst + uApproach, 0.2), 0.6, 1.4);
  vec2 up = rotA(u, -uDRot) * zoom;
  vec2 pp = rotA((up - uCamPrev.zw) * uCamPrev.y, uCamPrev.x);
  vec2 puv = 0.5 + pp * m / uRes;

  vec4 prev = clamp(texture(uPrev, puv), lo, hi);
  float inside = step(0.0, puv.x) * step(puv.x, 1.0) * step(0.0, puv.y) * step(puv.y, 1.0);
  fragColor = mix(cur, prev, uHist * inside);
}
"""

    /** Particles (needs COMMON and SEGS). */
    const val PARTICLE_V = """layout(location = 0) in vec3 position;
layout(location = 1) in vec4 aA;        // theta, radius, z0, rand
layout(location = 2) in vec4 aB;        // size, brightness, speedMul, hue

uniform sampler3D uNoise;
uniform float uLen;        // depth window of this layer
uniform float uTravelMod;  // camera travel, wrapped to a whole multiple of the window
uniform float uFlowMod;    // inflow travel (vortex), wrapped to the window
uniform float uCamTrail;   // camera travel during the shutter
uniform float uFlowTrail;  // inflow travel during the shutter
uniform float uRotTrail;   // rotational flow during the shutter
uniform vec2  uRes;
uniform float uTime;       // wrapped to 600 s (all twinkle rates are harmonics)
uniform float uAmount;     // phase-driven layer intensity
uniform float uHigh;
uniform float uHighGain;
uniform float uMaxPx;
uniform float uCentre;
uniform float uCoreDark;  // singularity: clear the dark heart of the vortex
uniform float uFarFade;   // fraction of the window where the far fade begins
uniform float uAperture;   // depth of field strength
uniform float uFocus;      // focus distance
uniform float uMinCoc;     // motes: always a little out of focus
uniform float uGasGlitter;
uniform float uColorMode;  // 0 stars, 1 gas palette, 2 warp palette
uniform float uSizeMul;    // sprite size multiplier (look-driven)
uniform float uHueC, uHueS, uXY, uFlowZ;
uniform vec3  uD0;

out vec3  vColor;
out vec2  vLocal;      // DOT: (along px from centre of capsule, across px); STREAK: (s, side)
out vec3  vShape;      // DOT: (half length px, radius px, bokeh 0..1)

vec3 camPoint(float d, float theta, float rad){ return tunnelToCam(theta, rad, d); }

void main(){
  float rnd = aA.w;
  float speedMul = aB.z;
  float d = mod(aA.z - uTravelMod * speedMul + uFlowMod, uLen) + 0.05;

  // organic variation: slow angular drift and radial breathing (harmonic rates)
  float k1 = floor(4.0 + 9.0 * rnd), k2 = floor(9.0 + 21.0 * fract(rnd * 7.31));
  float theta = aA.x + 0.30 * sin(uTime * k1 * (TAU / 600.0) + aA.z);
  float rad   = aA.y * (1.0 + 0.10 * sin(uTime * k2 * (TAU / 600.0) + aA.x * 3.0));

  float trailD = uCamTrail * speedMul - uFlowTrail;     // signed: inflow reverses trails
  float halfMin = 0.5 * min(uRes.x, uRes.y);

  // fade in at the far end, out before reaching the lens
  // far fade, and a near fade wide enough that a particle wrapping around the
  // depth window enters invisibly: when gas flows away from the camera
  // (vortex inflow) particles wrap from the far end to the lens, and a narrow
  // fade let them pop in for a frame
  float fade = smoothstep(uLen, uLen * uFarFade, d) * smoothstep(0.08, 0.9, d);

  // colour
  vec3 col;
  if (uColorMode < 0.5){
    vec3 cool = vec3(0.70, 0.82, 1.00), warm = vec3(1.00, 0.86, 0.66);
    col = mix(cool, warm, smoothstep(0.55, 0.95, aB.w));
    col = mix(col, palette(aB.w * 2.0) * 1.2 + 0.15, 0.55 * uVivid * step(0.35, fract(rnd * 3.1)));   // vivid: coloured specks
  } else if (uColorMode < 1.5){
    col = palette(vividHue(uHueC + (aB.w - 0.5) * 2.0 * uHueS, step(0.55, fract(rnd * 7.7)), uHueC));
    col = mix(col, vec3(1.0, 0.92, 0.82), (0.18 + 0.3 * step(0.86, fract(rnd * 13.7))) * mix(1.0, 0.3, uVivid));
  } else {
    col = mix(palette(0.05 + aB.w * mix(0.35, 1.0, uVivid)), vec3(0.92, 0.95, 1.0), (0.35 + 0.4 * step(0.7, fract(rnd * 5.3))) * mix(1.0, 0.45, uVivid));
  }

  // smooth twinkle; highs add a gentle shimmer to a subset (no strobing)
  float k3 = floor(20.0 + 60.0 * fract(rnd * 3.7));
  float tw = 0.5 + 0.5 * sin(uTime * k3 * (TAU / 600.0) + rnd * 91.0);
  float spark = (0.78 + 0.22 * tw) * (1.0 + uHigh * uHighGain * step(0.7, rnd) * tw);

  // concentrate glitter inside the gas (same field the raymarcher uses)
  float gasBoost = 1.0;
  if (uGasGlitter > 0.0){
    vec3 Q = noiseSpace(vec2(cos(theta), sin(theta)) * rad, uXY, uCamZ + d + uFlowZ);
    vec4 B = texture(uNoise, Q + uD0);
    gasBoost = mix(1.0, 0.25 + 1.9 * smoothstep(0.40, 0.70, mix(B.r, B.a, 0.42)), uGasGlitter);
  }

  vec3 Hc = camPoint(d, theta, rad);
  vec2 H = projectCam(Hc) * halfMin;
  vec2 centre = rotA(-uLook * uFocal, uRoll) * halfMin;   // vanishing point on screen
  float rs = length(H - centre) / halfMin;
  float centreK = mix(uCentre, 1.0, smoothstep(0.03, mix(0.36, 0.5, uVivid), rs)) * (1.0 - uCoreDark * exp(-rs * rs / 0.012));

  float basePx = aB.x * uSizeMul * uFocal * halfMin / d;
  float bright = aB.y * uAmount * fade * spark * gasBoost * centreK;

#if SEGS == 1
  // ---------------- DOT: capsule sprite with depth of field
  // trail tail bounded at 70 % of the head depth: when gas flows away faster
  // than the camera (vortex), trails point toward the lens and an unbounded
  // tail would project as a frame-wide streak for one frame
  vec3 Tc = camPoint(max(d + trailD, d * 0.7), theta - uRotTrail, rad);
  vec2 Tl = projectCam(Tc) * halfMin;

  // circle of confusion, capped (cocRadius in shaders/common.js): a
  // defocused disc never exceeds 2 x uBokehCap of the short side in diameter,
  // whatever the resolution, tier or phase aperture
  float r0 = 0.5 * basePx;
  float coc = cocRadius(d, uAperture, uFocus, halfMin, uMinCoc);
  float radius = clamp(max(r0, coc), 0.85, max(0.85, uMaxPx * uBokehSize));
  float bokeh = smoothstep(1.5, 5.0, radius) * step(r0 * 1.3, radius);
  // energy: a point spread over a larger disc gets dimmer; distant defocused
  // dust keeps a small visible floor
  float energy = clamp((r0 * r0 + 0.06) / (radius * radius), 0.0, 1.0);
  energy = mix(energy, max(energy, 0.08), bokeh);
  // smooth near-plane fade + foreground opacity, for defocused sprites only:
  // discs dissolve before they reach the lens instead of looming
  float nearK = smoothstep(uBokehNear.x, uBokehNear.y, d);
  energy *= mix(1.0, nearK * uBokehOpacity, bokeh);

  vec2 dir = H - Tl;
  float len = length(dir);
  vec2 dn = len > 1e-3 ? dir / len : vec2(1.0, 0.0);
  vec2 pn = vec2(-dn.y, dn.x);
  float halfLen = 0.5 * len;
  vec2 mid = 0.5 * (H + Tl);
  float along = position.x * 2.0 - 1.0;       // -1..1
  float side = position.y;                     // -1..1
  vec2 s = mid + dn * along * (halfLen + radius) + pn * side * radius;
  float smear = (2.0 * radius) / (2.0 * radius + len);

  vColor = col * bright * energy * smear;
  // bloom balance (uBokehCeil = 0.72 x the live bloom threshold):
  //  * a defocused disc is spread-out light, so its peak stays under the
  //    threshold and never blooms
  //  * an in-focus sparkle may glow, but its peak is held just above the
  //    threshold: a sub-pixel sprite's peak changes as it crosses pixel
  //    boundaries, and an unbounded peak made its bloom halo flash on and
  //    off from one frame to the next
  float peak = max(vColor.r, max(vColor.g, vColor.b));
  vColor *= min(1.0, uBokehCeil * mix(1.6, 1.0, bokeh) / max(peak, 1e-4));
  vColor *= uOut;
  vLocal = vec2(along * (halfLen + radius), side * radius);
  vShape = vec3(halfLen, radius, bokeh);
  bool cull = d < 0.06 || fade <= 0.0 || bright * energy < 1e-4;
#else
  // ---------------- STREAK: curved multi-segment trail
  float sv = position.x;                       // 0 head .. 1 tail
  float h = 1.0 / float(SEGS);
  float sa = max(sv - h, 0.0), sb = min(sv + h, 1.0);
  vec3 P  = camPoint(max(d + trailD * sv, d * 0.7), theta - uRotTrail * sv, rad);
  vec3 Pa = camPoint(max(d + trailD * sa, d * 0.7), theta - uRotTrail * sa, rad);
  vec3 Pb = camPoint(max(d + trailD * sb, d * 0.7), theta - uRotTrail * sb, rad);
  vec2 S  = projectCam(P) * halfMin;
  vec2 tdir = projectCam(Pb) * halfMin - projectCam(Pa) * halfMin;
  float tl = length(tdir);
  vec2 dn = tl > 1e-4 ? tdir / tl : vec2(1.0, 0.0);
  vec2 pn = vec2(-dn.y, dn.x);
  float wpx = aB.x * uSizeMul * uFocal * halfMin / P.z;
  float energy = 1.0;
  if (wpx < 1.3){ energy = wpx / 1.3; wpx = 1.3; }
  wpx = min(wpx, uMaxPx);
  vec2 s = S + pn * position.y * wpx * 0.5;
  // caps: push the first and last vertex outward along the trail
  s -= dn * wpx * 0.5 * (step(sv, 0.0) - step(1.0, sv));

  float lenPx = length(H - projectCam(camPoint(max(d + trailD, d * 0.7), theta - uRotTrail, rad)) * halfMin);
  float smear = wpx / (wpx + lenPx * 0.25);
  vColor = col * bright * energy * (0.3 + 0.7 * smear) * uOut;
  vLocal = vec2(sv, position.y);
  vShape = vec3(0.0);
  bool cull = d < 0.06 || fade <= 0.0 || bright * energy < 1e-4;
#endif

  gl_Position = cull ? vec4(2.0, 2.0, 2.0, 1.0) : vec4(s / (0.5 * uRes), 0.0, 1.0);
}
"""

    /** Particles (needs COMMON and SEGS). */
    const val PARTICLE_F = """in vec3 vColor;
in vec2 vLocal;
in vec3 vShape;
out vec4 fragColor;
void main(){
#if SEGS == 1
  float halfLen = vShape.x, radius = vShape.y, bokeh = vShape.z;
  float dx = max(abs(vLocal.x) - halfLen, 0.0);
  float dist = length(vec2(dx, vLocal.y)) / radius;        // capsule distance, 1 at the rim
  float gauss = exp(-dist * dist * 3.2);
  // bokeh: soft rimless bump (bokehProfile in shaders/common.js)
  float k = mix(gauss, bokehProfile(dist), bokeh);
  if (k < 0.004) discard;
  vec3 o = vColor * k;
  if (!(dot(o, vec3(1.0)) < 65000.0)) o = vec3(0.0);   // NaN/Inf firewall
  fragColor = vec4(o, 1.0);
#else
  float across = exp(-vLocal.y * vLocal.y * 3.0);
  float sv = clamp(vLocal.x, 0.0, 1.0);                      // 0 head .. 1 tail
  float along = pow(1.0 - sv, 1.6) * smoothstep(1.0, 0.75, sv);
  float head = exp(-sv * sv * 900.0) * 0.6;
  vec3 o = vColor * across * (along + head);
  if (!(dot(o, vec3(1.0)) < 65000.0)) o = vec3(0.0);   // NaN/Inf firewall
  fragColor = vec4(o, 1.0);
#endif
}
"""

    /** Energy ribbons and lightning arcs (needs COMMON). */
    const val RIBBON_V = """layout(location = 0) in vec2 aStrip;   // x: s along the ribbon 0..1, y: side -1..1
layout(location = 1) in vec4 aR0;      // theta0, radius factor, z0, rand
layout(location = 2) in vec4 aR1;      // length, width, brightness, pitch factor

uniform float uTravelMod;
uniform float uFlowMod;
uniform float uWin;
uniform vec2  uRes;
uniform float uAmount;    // phase-driven intensity
uniform float uHelix;     // helical wrap amount
uniform float uUndulate;  // slow sine undulation amount
uniform float uEvo;       // evolution clock, wrapped to 600 (rates are harmonics)
uniform float uFlowPhase; // pulse clock, wrapped to 600 (rates are harmonics)
uniform float uSegH;
uniform float uMaxPx;
uniform float uRadius, uHueC, uHueS;
uniform float uFar;       // depth where ribbons have faded out (phase-driven)
uniform float uWidth;     // ribbon width multiplier (phase-driven)
uniform float uJag;       // electric arcs: jagged multi-frequency kinks along the ribbon (storm)

out vec3  vColor;
out float vSide;
out float vCore;

vec3 ribbonPoint(float s, float d0){
  float L = aR1.x;
  float rnd = aR0.w;
  float d = d0 + s * L;
  float sL = s * L;
  float theta = aR0.x + uHelix * sL * (0.12 + 0.22 * aR1.w)
              + uUndulate * 0.35 * sin(sL * (0.21 + 0.17 * rnd) + uEvo * floor(20.0 + 40.0 * rnd) * (TAU / 600.0) + rnd * 11.0);
  float rad = aR0.y * uRadius * (1.0 + uUndulate * 0.16 * sin(sL * (0.33 + 0.2 * fract(rnd * 3.3)) - uEvo * floor(25.0 + 25.0 * fract(rnd * 3.3)) * (TAU / 600.0) + rnd * 7.0));
  if (uJag > 0.001){
    // lightning: three octaves of kinks; their phases crawl slowly (harmonic
    // rates), so arcs flicker organically without strobing
    float e = uEvo * (TAU / 600.0);
    float j = 0.55 * sin(sL * 2.3 + e * floor(40.0 + 30.0 * rnd) + rnd * 13.0)
            + 0.30 * sin(sL * 6.1 - e * floor(70.0 + 40.0 * rnd) + rnd * 29.0)
            + 0.15 * sin(sL * 15.7 + e * floor(110.0 + 50.0 * rnd) + rnd * 41.0);
    theta += uJag * 0.16 * j;
    rad *= 1.0 + uJag * 0.07 * sin(sL * 9.3 - e * floor(90.0 + 30.0 * rnd) + rnd * 5.0);
  }
  return tunnelToCam(theta, rad, max(d, 0.05));
}

void main(){
  float s = aStrip.x;
  float L = aR1.x;
  float d0 = mod(aR0.z - uTravelMod + uFlowMod, uWin) - L;

  float sa = max(s - uSegH, 0.0), sb = min(s + uSegH, 1.0);
  vec3 P  = ribbonPoint(s,  d0);
  vec3 Pa = ribbonPoint(sa, d0);
  vec3 Pb = ribbonPoint(sb, d0);
  float dP = d0 + s * L, dA = d0 + sa * L, dB = d0 + sb * L;
  float nearMin = min(dP, min(dA, dB));
  float valid = step(0.45, nearMin);

  float halfMin = 0.5 * min(uRes.x, uRes.y);
  vec2 S  = projectCam(P) * halfMin;
  vec2 dir = (projectCam(Pb) - projectCam(Pa)) * halfMin;
  float dl = length(dir);
  vec2 dn = dl > 1e-5 ? dir / dl : vec2(1.0, 0.0);
  vec2 perp = vec2(-dn.y, dn.x);

  float wpx = aR1.y * uWidth * mix(1.0, 0.6, uVivid) * uFocal * halfMin / max(P.z, 0.45);   // vivid: thinner, hotter
  float energy = 1.0;
  if (wpx < 1.6){ energy = wpx / 1.6; wpx = 1.6; }
  energy *= min(1.0, uMaxPx / wpx);
  wpx = min(wpx, uMaxPx);
  // the strip is 3x the visible width so the gaussian glow can fall off softly
  vec2 scr = S + perp * aStrip.y * wpx * 1.5 * valid;

  float rnd = aR0.w;
  float hue = uHueC + (rnd - 0.5) * 2.0 * uHueS + s * 0.22;
  vec3 c = mix(palette(hue), vec3(0.75, 0.92, 1.0), 0.45 * uJag);   // arcs burn electric white-cyan

  float taper = smoothstep(0.0, 0.16, s) * smoothstep(1.0, 0.84, s);
  float fadeD = smoothstep(uFar, uFar * 0.6, dP) * smoothstep(0.45, 2.4, nearMin) * valid;
  float pulse = 0.55 + 0.45 * sin(s * TAU * 1.6 - uFlowPhase * floor(70.0 + 60.0 * rnd) * (TAU / 600.0) + rnd * TAU);
  float b = aR1.z * uAmount * taper * fadeD * energy * pulse * mix(1.0, 1.2, uVivid);

  vColor = c * b * uOut;
  vSide = aStrip.y * 1.5;
  vCore = smoothstep(2.5, 6.0, wpx);
  gl_Position = vec4(scr / (0.5 * uRes), 0.0, 1.0);
}
"""

    /** Energy ribbons. */
    const val RIBBON_F = """in vec3  vColor;
in float vSide;
in float vCore;
out vec4 fragColor;
void main(){
  float x2 = vSide * vSide;
  float glow = exp(-x2 * 2.2);
  float core = exp(-x2 * 22.0) * vCore;
  vec3 col = vColor * (glow + core * 0.8) + vec3(1.0, 0.95, 0.9) * core * dot(vColor, vec3(0.3)) * 0.5;
  if (!(dot(col, vec3(1.0)) < 65000.0)) col = vec3(0.0);   // NaN/Inf firewall
  fragColor = vec4(col, 1.0);
}
"""

    /** Backdrop, gas, central light, singularity. */
    const val COMPOSITE_F = """uniform sampler2D uNeb;
uniform sampler3D uNoise;
uniform vec2  uRes;
uniform vec2  uNebRes;
uniform vec2  uCenter;     // vanishing point, screen units (half short side)
uniform float uBlur;
uniform float uLight;
uniform vec3  uLightCol;
uniform float uHaze;
uniform float uHazeHue;
uniform float uHazeRot;
uniform float uHazeZ;
uniform float uCoreDark;
uniform float uRing;
uniform float uGasGain;    // beat gain, applied after the temporal filter so it is never delayed
uniform float uOut;        // HDR pre-scale (1 on HDR targets)
uniform float uSharpen;    // vivid look: unsharp mask on the upsampled gas
in vec2 vUv;

vec3 hazePalette(float t){
  vec3 a = vec3(0.020, 0.018, 0.080);   // obsidian indigo
  vec3 b = vec3(0.090, 0.040, 0.170);   // muted violet
  vec3 c = vec3(0.020, 0.075, 0.140);   // deep teal
  vec3 d = vec3(0.140, 0.040, 0.090);   // dusky rose
  t = fract(t);
  return t < 0.33 ? mix(a, b, t / 0.33) : t < 0.66 ? mix(b, mix(c, d, 0.5), (t - 0.33) / 0.33) : mix(mix(c, d, 0.5), a, (t - 0.66) / 0.34);
}

out vec4 fragColor;
void main(){
  float m = 0.5 * min(uRes.x, uRes.y);
  vec2 p = (gl_FragCoord.xy - 0.5 * uRes) / m;
  vec2 cUv = 0.5 + uCenter * m / uRes;          // vanishing point in uv
  vec4 acc;
  if (uBlur > 0.0005){
    vec2 dv = vUv - cUv;
    acc = vec4(0.0);
    float ws = 0.0;
    for (int i = 0; i < 9; i++){
      float f = float(i) / 8.0;
      float w = 1.0 - 0.7 * f;
      acc += texture(uNeb, cUv + dv * (1.0 - uBlur * f)) * w;
      ws += w;
    }
    acc /= ws;
  } else {
    // tent-filtered upsample of the low-resolution gas: velvety, no blocks;
    // the vivid look adds an unsharp mask (centre minus tent) for crisp edges
    vec2 o = 0.5 / uNebRes;
    vec4 tent = 0.25 * (texture(uNeb, vUv + vec2(o.x, o.y)) + texture(uNeb, vUv + vec2(-o.x, o.y))
                + texture(uNeb, vUv + vec2(o.x, -o.y)) + texture(uNeb, vUv - o));
    if (uSharpen > 0.001){
      vec4 c = texture(uNeb, vUv);
      acc = max(c + (c - tent) * uSharpen, 0.0);
      acc.a = clamp(acc.a, 0.0, 1.0);
    } else {
      acc = tent;
    }
  }
  float T = clamp(acc.a, 0.0, 1.0);
  vec2 q = p - uCenter;
  float r2 = dot(q, q);
  float r = sqrt(r2);

  // backdrop at infinity: polar-ish coordinates around the vanishing point
  vec2 hq = vec2(cos(uHazeRot) * q.x - sin(uHazeRot) * q.y, sin(uHazeRot) * q.x + cos(uHazeRot) * q.y);
  vec4 h1 = texture(uNoise, vec3(hq * 0.23, uHazeZ));
  vec4 h2 = texture(uNoise, vec3(hq * 0.61 + 0.37, uHazeZ * 1.7 + 0.5));
  float hz = smoothstep(0.35, 0.85, h1.r * 0.7 + h2.a * 0.3);
  vec3 haze = hazePalette(uHazeHue + h1.g * 0.6) * (0.25 + 1.2 * hz) * uHaze * 0.3;
  haze *= 0.55 + 0.45 * smoothstep(0.0, 1.2, r);        // the axis stays the darkest

  vec3 col = acc.rgb / uOut * uGasGain + haze * T;               // work in true HDR, re-scale at the end

  // distant central light: soft multi-scale glow, only through thin gas
  float core = exp(-r2 * 70.0) * 0.12 + exp(-r2 * 14.0) * 0.07 + exp(-r * 3.0) * 0.03;
  col += uLightCol * uLight * core * (0.2 + 0.8 * T);

  // singularity (vortex): dark heart with a faint golden photon ring
  col *= 1.0 - uCoreDark * exp(-r2 / 0.0045);
  float ang = atan(q.y, q.x);
  float arcs = 0.45 + 0.55 * sin(ang * 2.0 + uHazeRot * 3.0) * sin(ang * 3.0 - uHazeRot * 2.0 + 1.3);
  float rr = (r - 0.08) / 0.03;                       // (no pow on negative bases: NaN)
  float ring = exp(-rr * rr) * max(arcs, 0.0);
  col += vec3(1.0, 0.70, 0.40) * ring * uRing * 0.16;

  // NaN/Inf firewall: one bad pixel would otherwise be spread over the whole
  // frame by the bloom blur
  if (!(dot(col, vec3(1.0)) < 65000.0)) col = vec3(0.0);
  fragColor = vec4(col * uOut, 1.0);
}
"""

    /** Bloom: bright parts. */
    const val HIGH_F = """in vec2 vUv;
uniform sampler2D tx;
uniform float uTh, uKnee;
out vec4 fragColor;
void main(){
  vec3 c = texture(tx, vUv).rgb;
  fragColor = vec4(c * smoothstep(uTh, uTh + uKnee, dot(c, vec3(0.2126, 0.7152, 0.0722))), 1.0);
}
"""

    /** Bloom: one blur direction. */
    const val BLUR_F = """in vec2 vUv;
uniform sampler2D tx;
uniform vec2 uDir;       // one texel along the blur axis
uniform int uN;
uniform float uW0;
uniform vec2 uOW[12];    // (offset, weight): each fetch covers two gaussian taps
out vec4 fragColor;
void main(){
  vec3 c = texture(tx, vUv).rgb * uW0;
  for (int i = 0; i < uN; i++){
    vec2 o = uDir * uOW[i].x;
    c += (texture(tx, vUv + o).rgb + texture(tx, vUv - o).rgb) * uOW[i].y;
  }
  fragColor = vec4(c, 1.0);
}
"""

    /** Bloom: sum of the five sizes. */
    const val COMBINE_F = """in vec2 vUv;
uniform sampler2D b0, b1, b2, b3, b4;
uniform float uStrength, uRadius;
out vec4 fragColor;
float k(float f){ return mix(f, 1.2 - f, uRadius); }
void main(){
  fragColor = vec4(uStrength * (k(0.55) * texture(b0, vUv).rgb
    + k(0.70) * vec3(1.0, 0.98, 1.0) * texture(b1, vUv).rgb
    + k(0.85) * vec3(0.96, 0.95, 1.02) * texture(b2, vUv).rgb
    + k(1.00) * vec3(0.9, 0.9, 1.05) * texture(b3, vUv).rgb
    + k(0.90) * vec3(0.84, 0.84, 1.08) * texture(b4, vUv).rgb), 1.0);
}
"""

    /** Bloom + colour grade + theme tint. */
    const val FINAL_F = """uniform sampler2D tDiffuse;
uniform sampler2D tBloom;
uniform mat3 uHue;             // app theme tint (hue rotation, display space)
uniform float uExposure, uSat, uVignette, uCA, uIn, uHuePreserve, uContrast, uVibrance;
uniform vec2 uRes;
in vec2 vUv;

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

out vec4 fragColor;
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
  c += vec3(0.004, 0.003, 0.016) * (1.0 - smoothstep(0.0, 0.25, l));
  c *= mix(vec3(1.0), vec3(1.02, 1.0, 0.97), smoothstep(0.45, 0.9, l));
  c = max(mix(vec3(l), c, uSat), 0.0);
  // vibrance: lift saturation most where colour is still muted
  float mx = max(c.r, max(c.g, c.b)), mn = min(c.r, min(c.g, c.b));
  float satNow = (mx - mn) / max(mx, 1e-4);
  c = max(mix(vec3(dot(c, vec3(0.2126, 0.7152, 0.0722))), c, 1.0 + uVibrance * (1.0 - satNow)), 0.0);
  c *= mix(1.0, smoothstep(1.55, 0.2, r), uVignette);
  c = toSRGB(clamp(c, 0.0, 1.0));
  c = mix(c, c * c * (3.0 - 2.0 * c), uContrast);   // S-curve in display space
  c = clamp(uHue * c, 0.0, 1.0);
  c += (ign(gl_FragCoord.xy) - 0.5) / 255.0;   // static dither: no banding, no flicker
  fragColor = vec4(c, 1.0);
}
"""

}
