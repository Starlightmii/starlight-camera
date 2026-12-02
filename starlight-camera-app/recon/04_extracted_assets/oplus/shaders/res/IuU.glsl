#version 300 es
#extension GL_EXT_YUV_target: require

precision mediump float;

uniform sampler2D uTexture2D;
uniform __samplerExternal2DY2YEXT uTextureOES;
uniform bool uIsOesTexture;
uniform int uReverseUV;

in vec2 vTexCoords;
layout(location = 0) out vec4 vRgbaOutput;
layout(location = 1) out vec4 vArgbOutput;

void main() {
    vec4 outputColor;

    if (uIsOesTexture) {
        yuvCscStandardEXT conv_standard = itu_601_full_range;
        vec4 originData = texture(uTextureOES, vTexCoords);
        vec3 yuv = mix(originData.xyz, originData.xzy, float(uReverseUV));
        outputColor = vec4(yuv_2_rgb(yuv, conv_standard), 1.0);
    } else {
        outputColor = texture(uTexture2D, vTexCoords);
    }

    vRgbaOutput = outputColor;
    vArgbOutput = outputColor;
}