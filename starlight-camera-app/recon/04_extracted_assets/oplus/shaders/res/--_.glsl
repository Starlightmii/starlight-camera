#version 300 es
#extension GL_EXT_YUV_target : require

precision highp float;

uniform sampler2D uTexture2D;
uniform __samplerExternal2DY2YEXT uTextureOES;
uniform bool uIsOesTexture;
uniform vec2 uInputResolution;
uniform vec2 uOutputResolution;

in vec2 vTexCoords;
out vec4 vFragColor;

void main() {
    vec2 scale = uInputResolution / uOutputResolution;
    vec2 texelSize = 1.0 / uInputResolution;

    vec2 outPixel = floor(vTexCoords * uOutputResolution);
    vec2 areaStart = outPixel * scale;
    vec2 areaEnd = areaStart + scale;

    ivec2 first = ivec2(floor(areaStart));
    int maxX = int(ceil(scale.x)) + 1;
    int maxY = int(ceil(scale.y)) + 1;

    float gray = 0.0;
    float totalWeight = 0.0;

    for (int j = 0; j < maxY; j++) {
        int py = first.y + j;
        float wy = min(float(py + 1), areaEnd.y) - max(float(py), areaStart.y);

        if (wy <= 0.0) {
            continue;
        }

        for (int i = 0; i < maxX; i++) {
            int px = first.x + i;
            float wx = min(float(px + 1), areaEnd.x) - max(float(px), areaStart.x);

            if (wx <= 0.0) {
                continue;
            }

            float weight = wx * wy;
            vec2 tc = (vec2(float(px), float(py)) + 0.5) * texelSize;

            float sample_val;

            if (uIsOesTexture) {
                sample_val = texture(uTextureOES, tc).x;
            } else {
                sample_val = dot(texture(uTexture2D, tc).rgb, vec3(0.299, 0.587, 0.114));
            }

            gray += weight * sample_val;
            totalWeight += weight;
        }
    }

    vFragColor.r = gray / totalWeight;
}