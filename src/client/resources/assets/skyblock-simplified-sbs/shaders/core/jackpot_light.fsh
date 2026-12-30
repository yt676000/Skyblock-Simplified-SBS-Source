#version 330
#extension GL_ARB_separate_shader_objects : require

// The light of the jackpot: a swirling cloud, rainbow beams, shock waves whose colours split at the edge, and the
// electric rim around the item. One quad over the screen, added to what is behind it.
//
// texCoord0 is the place seen from the item, in radii of its circle. The vertex colour carries the time in red and green
// (16 bits, see JackpotLight.TIME) and the strength in blue. Sampler0 is a noise that repeats: two fine ones in red and
// green, a soft one in blue. With SIMPLE a pixel reads it twice, otherwise ten times.

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

const float TAU = 6.2831853;
const float BLAST = 0.45;
const float SECONDS = 4.0;
// The time line was made for a circle of this size.
const float UNIT = 1.64;

vec3 rainbow(float h) {
    return 0.5 + 0.5 * cos(TAU * (h + vec3(0.0, -1.0 / 3.0, -2.0 / 3.0)));
}

mat2 turn(float a) {
    float s = sin(a);
    float c = cos(a);
    return mat2(c, s, -s, c);
}

void main() {
    float t = (floor(vertexColor.r * 255.0 + 0.5) * 256.0 + floor(vertexColor.g * 255.0 + 0.5)) / 65535.0 * SECONDS;
    float u = max(t - BLAST, 0.0);
    float on = t > BLAST ? 1.0 : 0.0;
    float before = clamp(t / BLAST, 0.0, 1.0);
    float pull = before * before * (3.0 - 2.0 * before) * (1.0 - smoothstep(BLAST, BLAST + 0.05, t));

    vec2 p = vec2(texCoord0.x, -texCoord0.y) * UNIT;
    float r = length(p) + 0.001;
    vec2 d = p / r;
    float open = 1.0 - exp(-2.5 * u);
    float swirl = 0.35 * t + 1.5 * (1.0 - exp(-1.8 * u));
    vec3 light = vec3(0.0);

    // The cloud. Before the blast it is drawn in, after it it is thrown out.
    float far = on > 0.0 ? 1.2 + 4.6 * open : 8.5 - 7.3 * before * before;
    float wide = on > 0.0 ? 0.7 + 3.0 * open : 2.6 - 1.9 * before;
    float grow = on > 0.0 ? 0.35 + open + 0.1 * u : 1.5 - 1.15 * before;
    float k = (r - far) / wide;
    float cloud = exp(-k * k) * smoothstep(1.3, 2.8, r)
            * (on > 0.0 ? smoothstep(0.0, 0.08, u) * (0.34 + 1.6 * exp(-5.0 * u)) : 0.6 * pull);
    if (cloud > 0.004) {
        vec2 q = turn(-swirl - 1.6 * exp(-0.35 * r)) * p / grow;
#ifdef SIMPLE
        vec3 n = texture(Sampler0, q * 0.19 + vec2(0.02 * t, 0.0)).rgb;
        float f = n.r;
        float w = smoothstep(0.35, 0.65, n.b);
#else
        vec2 warp = vec2(texture(Sampler0, q * 0.075 + vec2(0.03 * t, 0.1)).b,
                texture(Sampler0, q * 0.075 + vec2(0.4, 0.7 - 0.03 * t)).b) - 0.5;
        vec2 at = q * 0.19 + warp * 0.36;
        float f = 0.74 * texture(Sampler0, at + vec2(0.0, 0.035 * t)).r
                + 0.26 * texture(Sampler0, at * 3.1 - vec2(0.05 * t, 0.0)).g;
        float w = smoothstep(-0.14, 0.14, warp.x);
#endif
        float body = smoothstep(0.42, 0.78, f);
        float ridge = max(1.0 - abs(2.0 * f - 1.0), 0.0);
        float thread = pow(ridge, 22.0);
        float hot = clamp(on * exp(-4.5 * u) * (0.35 + body), 0.0, 1.0);
        vec3 deep = mix(vec3(0.20, 0.02, 1.0), vec3(1.0, 0.04, 0.42), w);
        vec3 line = mix(vec3(0.05, 0.75, 1.0), vec3(1.0, 0.55, 0.06), w);
        light += cloud * ((body * body * 0.60 * deep + thread * 0.60 * line) * (1.0 - hot)
                + (body * 0.55 + thread * 0.9) * hot * vec3(1.95, 0.94, 0.26));
    }

    float angle = atan(d.y, d.x);
    if (on > 0.0) {
        // Beams of two widths that turn against each other, with dust drifting through them.
        float broad = smoothstep(0.52, 0.74, texture(Sampler0, turn(-0.3 * swirl) * d * 0.33 + vec2(0.027 * t, 0.3)).b);
        float beam = broad * 0.85;
#ifndef SIMPLE
        beam += 0.75 * smoothstep(0.56, 0.78, texture(Sampler0, turn(0.3 * swirl) * d * 1.1 + vec2(0.6, 0.04 * t)).b);
        beam *= 0.55 + 0.9 * texture(Sampler0, p * 0.09 - d * t * 0.19).g;
#endif
        beam *= exp(-r / (1.5 + 6.5 * (1.0 - exp(-3.5 * u)))) * smoothstep(0.95, 2.6, r)
                * smoothstep(0.02, 0.22, u) * (1.25 + 0.9 * exp(-3.0 * u) + 0.12 * sin(5.0 * u)) * 1.7;
        vec3 hue = rainbow(angle * 2.0 / TAU + 0.16 * t);
        light += beam * hue * hue;

        // Three shock waves; each colour runs at its own radius.
        float bend = 1.0;
#ifndef SIMPLE
        bend += 0.10 * (texture(Sampler0, d * 0.28 + 0.19 * t).b - 0.5);
#endif
        vec3 q = r * bend * vec3(0.95, 1.0, 1.05);
        for (int i = 0; i < 3; i++) {
            vec4 wave = i == 0 ? vec4(0.0, 13.0, 2.8, 0.16) : i == 1 ? vec4(0.10, 8.5, 1.8, 0.10) : vec4(0.55, 6.5, 1.1, 0.07);
            float v = u - wave.x;
            if (v > 0.0) {
                vec3 e = (q - 0.3 - wave.y * pow(v, 0.8)) / (wave.w * (1.0 + 2.2 * v));
                light += exp(-e * e) * wave.z * exp(-2.3 * v);
            }
        }

        // The rim, two thin arcs that jump, and two dashed rings around the headline.
        float rim = smoothstep(0.12, 0.4, u);
        float jag = 0.0;
#ifndef SIMPLE
        jag = texture(Sampler0, d * 0.63 + vec2(0.38 * t, 0.0)).r - 0.5;
#endif
        float circle = 1.96 * rim;
        float e1 = abs(r - circle + jag * 0.30);
        float e2 = abs(r - circle - jag * 0.20);
        light += (exp(-30.0 * e1) * 1.5 + exp(-42.0 * e2) + exp(-5.0 * e1) * 0.12) * rim
                * (1.5 + 0.25 * sin(7.0 * u)) * vec3(0.95, 0.32, 1.35);
        float edge = 0.02 + 0.008 * r;
        vec2 dash = abs(fract(vec2(angle * 40.0 / TAU + 1.6 * swirl, angle * 64.0 / TAU - 1.9 * swirl)) - 0.5);
        vec2 ring = (1.0 - smoothstep(0.02, 0.02 + edge, abs(vec2(r) - vec2(3.30, 3.48) * rim)))
                * (1.0 - smoothstep(0.29, 0.33, dash)) * rim;
        light += ring.x * vec3(1.6, 0.8, 0.10) + ring.y * vec3(0.08, 0.9, 1.6);

        // The streak of the blast.
        light += exp(-16.0 * abs(p.y) - 0.28 * abs(p.x)) * smoothstep(0.0, 0.03, u) * 5.0 * exp(-6.0 * u)
                * vec3(0.35, 0.55, 1.3);
    }

    // The glow in the middle.
    float g = r / (0.35 + 0.5 * pull + 1.6 * on * smoothstep(0.0, 0.15, u));
    light += exp(-g * g) * (1.6 * pull + on * (0.30 + 4.0 * exp(-9.0 * u))) * vec3(0.35, 0.15, 0.5);

    // The headline's band and the item stand on a darker ground, or the light would swallow them. Elsewhere alpha is 0:
    // the light is added there, it covers nothing.
    float shown = on * smoothstep(0.12, 0.4, u);
    float band = smoothstep(2.05, 2.25, r) * (1.0 - smoothstep(3.0, 3.2, r)) * shown;
    float shade = max(0.62 * band, 0.45 * (1.0 - smoothstep(1.5, 2.0, r)) * shown);
    light *= 1.0 - 0.8 * band;
    // Cutting off the last bit keeps the dark dark.
    light = pow(max(light - 0.004, 0.0), vec3(1.0 / 2.2)) * vertexColor.b;
    fragColor = vec4(min(light, 1.0), shade * vertexColor.b);
}
