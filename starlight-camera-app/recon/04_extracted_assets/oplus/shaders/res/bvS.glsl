#version 300 es
#extension GL_EXT_YUV_target: require

precision mediump float;

uniform __samplerExternal2DY2YEXT uTextureOES;

const vec3 LUMA_BT601 = vec3(0.299, 0.587, 0.114);

in vec2 vTexCoords;
out vec4 vFragColor;

void main() {
    vFragColor.r = texture(uTextureOES, vTexCoords).r;
}