#version 150
in vec3 Position;
in vec2 UV0;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform sampler2D DepthSampler;
uniform vec2 Texel;
uniform float Radius;
out vec2 uv;
void main() {
    uv = Position.xy * 0.5 + 0.5;
    // UV0 = центр плитки 1/32 x 1/18 экрана; ищем руку в ней и вокруг на радиус свечения
    vec2 area = vec2(0.5 / 32.0, 0.5 / 18.0) + Radius * Texel;
    bool found = false;
    for (int x = -6; x <= 6 && !found; x++)
        for (int y = -6; y <= 6 && !found; y++)
            found = textureLod(DepthSampler, UV0 + vec2(float(x), float(y)) / 6.0 * area, 0.0).r < 0.99999;
    // пустая плитка уходит за экран, и пиксели в ней не считаются
    gl_Position = found ? ProjMat * ModelViewMat * vec4(Position, 1.0) : vec4(2.0, 2.0, 2.0, 1.0);
}
