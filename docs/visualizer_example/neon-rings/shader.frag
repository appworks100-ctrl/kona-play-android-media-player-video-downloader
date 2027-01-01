// Neon Rings: example style for KONA Play. Each ring is one part of the spectrum, bass inside.
void mainImage(out vec4 fragColor, in vec2 fragCoord) {
    vec2 p = (fragCoord - 0.5 * iResolution.xy) / min(iResolution.x, iResolution.y);
    float r = length(p) * (1.0 - 0.05 * uBeat);
    vec3 col = vec3(0.01, 0.015, 0.04) * (1.0 + uEnergy);

    float n = floor(p_rings + 0.5);
    for (float i = 0.0; i < n; i++) {
        float x = (i + 0.5) / n;
        float level = texture(iChannel1, vec2(x, 0.5)).r;
        float a = atan(p.y, p.x) + (mod(i, 2.0) * 2.0 - 1.0) * uFlow * 0.25 * p_spin * (1.0 - 0.6 * x);
        float wave = texture(iChannel0, vec2(0.5 + 0.5 * cos(a), 0.75)).r - 0.5;
        float radius = 0.08 + 0.40 * x + 0.05 * wave;
        float d = abs(r - radius);
        float arc = 0.35 + 0.65 * smoothstep(-0.2, 0.9, cos(a * (2.0 + mod(i, 3.0))));
        vec3 tint = mix(vec3(0.1, 0.8, 1.0), vec3(0.65, 0.35, 1.0), x);
        col += tint * arc * (0.15 + 1.6 * level) * 0.0028 * p_glow / (d + 0.0025);
    }
    col += vec3(0.5, 0.9, 1.0) * p_glow * (0.25 + uBeat) * exp(-r * r * 260.0);
    fragColor = vec4(1.0 - exp(-col), 1.0);
}
