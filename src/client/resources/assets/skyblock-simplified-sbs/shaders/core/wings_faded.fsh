#version 330

// Wings with less than full opacity: as many pixels as the vertex alpha says stay, the others are left out
// in an even pattern on the screen. What stays is solid and writes its depth, what is left out does not.

#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;

in float sphericalVertexDistance;
in float cylindricalVertexDistance;
#ifdef PER_FACE_LIGHTING
in vec4 vertexPerFaceColorBack;
in vec4 vertexPerFaceColorFront;
#else
in vec4 vertexColor;
#endif
in vec4 lightMapColor;
in vec2 texCoord0;

out vec4 fragColor;

// 0..63/64, every value once in 8 x 8 pixels and neighbours far apart.
float threshold(ivec2 pixel) {
    int x = pixel.x & 7;
    int y = pixel.y & 7;
    int mixed = x ^ y;
    int value = 0;
    for (int bit = 0; bit < 3; bit++) {
        value |= ((mixed >> bit) & 1) << (5 - 2 * bit);
        value |= ((y >> bit) & 1) << (4 - 2 * bit);
    }
    return float(value) / 64.0;
}

void main() {
    vec4 color = texture(Sampler0, texCoord0);
    if (color.a < 0.1) {
        discard;
    }
#ifdef PER_FACE_LIGHTING
    vec4 shade = gl_FrontFacing ? vertexPerFaceColorFront : vertexPerFaceColorBack;
#else
    vec4 shade = vertexColor;
#endif
    if (shade.a <= threshold(ivec2(gl_FragCoord.xy))) {
        discard;
    }
    color.rgb *= shade.rgb * ColorModulator.rgb * lightMapColor.rgb;
    fragColor = apply_fog(vec4(color.rgb, 1.0), sphericalVertexDistance, cylindricalVertexDistance,
            FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
