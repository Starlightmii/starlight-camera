#version 300 es
#extension GL_EXT_YUV_target: require
#extension GL_OES_EGL_image_external_essl3 : require

precision highp float;
in vec2 vSharedTexCoord;
uniform __samplerExternal2DY2YEXT uTexture;
uniform samplerExternalOES uTextureSamplerOES;
uniform bool uReverseUV;
// 1024 x 1 gammaCurve
uniform sampler2D uTransformCurve;
uniform bool uIsDownTransform;
layout (yuv) out vec4 outColor;

void main() {
    if (uIsDownTransform) {
        yuvCscStandardEXT conv_standard = itu_601_full_range;

        vec3 sdrColor = vec3(0.0);
        vec3 hdrColor = texture(uTextureSamplerOES, vSharedTexCoord).rgb;
        const float kCurveMaxIndex = 1023.0;
        int curveIndexR = int(clamp(hdrColor.r, 0.0, 1.0) * kCurveMaxIndex + 0.5);
        int curveIndexG = int(clamp(hdrColor.g, 0.0, 1.0) * kCurveMaxIndex + 0.5);
        int curveIndexB = int(clamp(hdrColor.b, 0.0, 1.0) * kCurveMaxIndex + 0.5);
        sdrColor.r = texelFetch(uTransformCurve, ivec2(curveIndexR, 0), 0).r;
        sdrColor.g = texelFetch(uTransformCurve, ivec2(curveIndexG, 0), 0).r;
        sdrColor.b = texelFetch(uTransformCurve, ivec2(curveIndexB, 0), 0).r;

        vec3 yuv = rgb_2_yuv(sdrColor.rgb, conv_standard);
        outColor = vec4(yuv, 1.0);
    } else {
        outColor = texture(uTexture, vSharedTexCoord);
    }
}