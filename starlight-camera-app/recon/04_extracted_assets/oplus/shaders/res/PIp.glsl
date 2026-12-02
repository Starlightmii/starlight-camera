#version 300 es
#extension GL_EXT_YUV_target: require

precision highp float;

uniform __samplerExternal2DY2YEXT uTextureOES;
uniform int uDownsampleGridSize;
in vec2 vTexCoords;
out vec4 vFragColor;

const vec3 LUMA_BT601 = vec3(0.299, 0.587, 0.114);

void main() {
    vec2 dx = dFdx(vTexCoords);
    vec2 dy = dFdy(vTexCoords);
    float gray = 0.0;
    int gridSizeInt = max(uDownsampleGridSize, 1);
    float gridSize = float(gridSizeInt);

    for (int j = 0; j < gridSizeInt; j++) {
        for (int i = 0; i < gridSizeInt; i++) {
            vec2 offset = (vec2(float(i), float(j)) + 0.5) / gridSize - 0.5;
            gray += texture(uTextureOES, vTexCoords + offset.x * dx + offset.y * dy).r;
        }
    }

    gray /= gridSize * gridSize;
    vFragColor.r = gray;
}