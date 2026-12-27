#version 150
// SkyRight и SkyUp уже умножены на тангенс угла обзора
uniform vec3 SkyRight;
uniform vec3 SkyUp;
uniform vec3 SkyLook;
uniform vec3 ColorA;
uniform vec3 ColorB;
uniform float Time;
uniform float Mode;
uniform float Detail;
uniform float Alpha;
in vec2 screen;
out vec4 fragColor;

float hash(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}
float noise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}
float fbm(vec3 p) {
    float s = 0.0, a = 0.5;
    int n = Detail > 1.5 ? 5 : Detail > 0.5 ? 4 : 3;
    for (int i = 0; i < n; i++) { s += a * noise(p); p = p * 2.03 + 7.1; a *= 0.5; }
    return s;
}
float stars(vec3 d, float scale, float amount) {
    vec3 p = d * scale, id = floor(p);
    float h = hash(id);
    if (h < 1.0 - amount) return 0.0;
    vec3 at = vec3(hash(id + 3.1), hash(id + 5.7), hash(id + 9.2)) * 0.5 + 0.25;
    float twinkle = 0.65 + 0.35 * sin(Time * (1.0 + 3.0 * fract(h * 77.0)) + h * 900.0);
    return pow(smoothstep(0.17, 0.0, length(fract(p) - at)), 1.6) * 2.2 * twinkle * (0.4 + 0.6 * fract(h * 311.0));
}

void main() {
    vec3 d = normalize(SkyLook + SkyRight * screen.x + SkyUp * screen.y);
    // к горизонту небо растворяется в обычном, поэтому туман мира не обрезается линией
    float show = smoothstep(-0.06, 0.3, d.y) * Alpha;
    if (show <= 0.004) discard;
    vec3 col = mix(vec3(0.035, 0.035, 0.075) + ColorA * 0.07, vec3(0.006, 0.007, 0.022), smoothstep(0.0, 0.75, d.y));
    float light = 0.0;

    if (Mode < 0.5) { // северное сияние: занавес набирается слоями по высоте
        int steps = Detail > 1.5 ? 26 : Detail > 0.5 ? 18 : 10;
        float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
        vec3 sum = vec3(0.0);
        for (int i = 0; i < steps; i++) {
            float k = (float(i) + jitter) / float(steps);
            vec2 p = d.xz / max(0.06, d.y) * (0.75 + k * 0.75);
            float bend = noise(vec3(p * 0.55, Time * 0.05)) * 2.6;
            float line = abs(sin(p.x * 1.15 + bend * 1.7 + p.y * 0.35 + Time * 0.03));
            float curtain = pow(1.0 - line, 7.0) * (0.35 + 0.95 * noise(vec3(p.y * 2.6 + bend, p.x * 0.8, Time * 0.16)));
            sum += mix(ColorA, ColorB, smoothstep(0.1, 0.85, k)) * curtain * exp(-k * 1.5) * smoothstep(0.0, 0.12, k);
        }
        col += sum * (6.2 / float(steps)) * smoothstep(0.05, 0.32, d.y);
        light = max(stars(d, 46.0, 0.018), stars(d, 80.0, 0.01) * 0.7);
    } else if (Mode < 1.5) { // туманность
        vec3 p = d * 2.1 + vec3(Time * 0.006, 0.0, Time * 0.004);
        float warp = fbm(p + 3.7), cloud = fbm(p * 1.4 + warp * 2.1), dust = fbm(p * 2.6 - warp * 1.3);
        float body = smoothstep(0.38, 0.85, cloud);
        col += mix(ColorA, ColorB, smoothstep(0.35, 0.65, warp)) * body * 1.5;
        col += vec3(1.0, 0.92, 0.88) * pow(body, 4.0) * 0.55;
        col *= 1.0 - 0.65 * smoothstep(0.5, 0.75, dust);
        light = max(stars(d, 46.0, 0.03), stars(d, 80.0, 0.02) * 0.6);
    } else { // галактика: наклонённая полоса с тёмными прожилками
        float turn = Time * 0.004, off = dot(d, normalize(vec3(0.55 * cos(turn), 0.42, 0.72)));
        float cloud = fbm(d * 3.4), lane = fbm(d * 7.0 + 4.0);
        float band = exp(-pow(off + (cloud - 0.45) * 0.28, 2.0) * 22.0);
        vec3 tone = mix(ColorA, ColorB, smoothstep(0.3, 0.62, cloud));
        col += tone * band * (0.35 + 0.9 * cloud) * (1.0 - 0.55 * smoothstep(0.45, 0.65, lane) * band);
        col += vec3(1.0, 0.95, 0.9) * pow(band, 5.0) * 0.16;
        light = max(stars(d, 46.0, 0.025 + band * 0.05), stars(d, 88.0, 0.02 + band * 0.12) * 0.75);
    }
    col += light * mix(vec3(1.0), mix(ColorA, ColorB, fract(d.x * 31.0)) + 0.3, 0.3);
    col = 1.0 - exp(-col * 1.25);
    // едва заметный шум убирает полосы на тёмных переходах
    col += (hash(vec3(gl_FragCoord.xy, 1.0)) - 0.5) / 255.0;
    fragColor = vec4(max(col, 0.0), show);
}
