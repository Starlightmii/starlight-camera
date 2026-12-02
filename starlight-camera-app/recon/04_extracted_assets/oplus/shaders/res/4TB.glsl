#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require

precision mediump float;

uniform sampler2D uTexture2D;
uniform samplerExternalOES uTextureOES;
uniform bool uIsOesTexture;
uniform int uReverseUV;

in vec2 vTexCoords;
out vec4 vFragColor;

void main() {
    if (uIsOesTexture) {
        vFragColor = vec4(1.0, texture(uTextureOES, vTexCoords).rgb);
    } else {
        vFragColor = vec4(1.0, texture(uTexture2D, vTexCoords).rgb);
    }
}