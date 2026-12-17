#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

void main() {
    vec4 tex = texture(Sampler0, texCoord0);
    // Normalize black-level of dark-sky astrophotos so background pixels never produce square seams.
    vec3 normRgb = max(tex.rgb - vec3(0.045), vec3(0.0)) * 1.08;
    vec2 centered = texCoord0 * 2.0 - 1.0;
    float r = length(centered);
    float radialFade = 1.0 - smoothstep(0.62, 0.98, r);
    normRgb *= radialFade;

    float luma = dot(normRgb, vec3(0.299, 0.587, 0.114));
    if (luma < 0.004) discard;

    vec4 outCol = vec4(normRgb, 1.0) * vertexColor * ColorModulator;
    outCol.a = clamp(luma * 2.2, 0.0, 1.0) * vertexColor.a * ColorModulator.a;
    if (outCol.a < 0.005) discard;
    fragColor = outCol;
}
