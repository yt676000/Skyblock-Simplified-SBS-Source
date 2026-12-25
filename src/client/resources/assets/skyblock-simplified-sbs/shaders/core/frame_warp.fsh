#version 330
#extension GL_ARB_separate_shader_objects : require

// Frame Warp (developer prototype): re-aims the finished world image by the mouse movement that
// arrived after the frame's camera was fixed. Pure rotation, so no depth is needed: every output
// pixel's view ray is turned back into the old camera's space and looked up there.

uniform sampler2D InSampler;

layout(std140) uniform FrameWarpInfo {
    // xy: tan(half fov) horizontally and vertically; zw unused.
    vec4 TanHalfFov;
    // Columns of the 3x3 rotation new-camera -> old-camera (w unused).
    vec4 Col0;
    vec4 Col1;
    vec4 Col2;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 ndc = texCoord * 2.0 - 1.0;
    vec3 ray = vec3(ndc.x * TanHalfFov.x, ndc.y * TanHalfFov.y, -1.0);
    vec3 old = mat3(Col0.xyz, Col1.xyz, Col2.xyz) * ray;
    // Behind the old camera: nothing to show. Cannot happen for the small angles one frame
    // allows, but a huge flick must not sample a mirrored image.
    if (old.z > -1.0e-4) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec2 src = vec2(old.x / (-old.z) / TanHalfFov.x, old.y / (-old.z) / TanHalfFov.y) * 0.5 + 0.5;
    // Stage 1 has no overscan: outside the rendered image the edge pixel is stretched (clamp sampler).
    fragColor = vec4(texture(InSampler, src).rgb, 1.0);
}
