#version 150
uniform sampler2D DepthSampler;
uniform vec3 GlowColor;
uniform vec3 GlowColor2;
uniform vec2 Texel;
uniform float Radius;
uniform float Power;
uniform float Time;
in vec2 uv;
out vec4 fragColor;

bool hand(vec2 p) { return texture(DepthSampler, p).r < 0.99999; }

void main() {
    bool inside = hand(uv);
    // поворот лучей свой у каждого пикселя: вместо полос получается ровный мягкий свет
    float noise = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    float nearest = Radius + 1.0;
    // внутри силуэта нужна только тонкая кромка, далеко искать незачем
    float reach = inside ? Radius * 0.35 : Radius;
    for (int ring = 0; ring < 10; ring++) {
        float d = reach * (float(ring) + 0.35 + 0.65 * noise) / 10.0;
        for (int i = 0; i < 14; i++) {
            float a = (float(i) + noise) * 0.4487990;
            if (hand(uv + vec2(cos(a), sin(a)) * d * Texel) != inside) { nearest = d; break; }
        }
        if (nearest <= Radius) break;
    }
    if (nearest > Radius) discard;
    float f = 1.0 - nearest / (Radius + 1.0);
    float line = smoothstep(0.72, 0.96, f);           // яркая неоновая кромка
    float alpha = inside ? line * 0.85 : f * f * 0.8 + line;
    // два цвета медленно текут вдоль руки
    float wave = 0.5 + 0.5 * sin((uv.x * 1.3 + uv.y) * 7.0 - Time * 1.8);
    vec3 color = mix(GlowColor, GlowColor2, wave);
    color = mix(color, vec3(1.0), line * 0.5);
    fragColor = vec4(color, clamp(alpha * Power, 0.0, 1.0));
}
