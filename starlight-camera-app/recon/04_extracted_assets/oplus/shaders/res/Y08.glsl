#version 300 es
#extension GL_EXT_YUV_target: require
#extension GL_OES_texture_3D : enable

precision mediump float;
precision mediump sampler3D;


uniform sampler2D uTexture2D;
uniform __samplerExternal2DY2YEXT uTextureOES;
uniform bool uIsOesTexture;
uniform int uReverseUV;

uniform bool uNeedLut;
uniform sampler3D uLut3dTexture;
uniform float uLutSize;

uniform bool uNeedHdrTransform;
uniform sampler2D uTransformTexture;
// uTransformTexture 第 0 行为 hdr transform lut，第 1 行为 gtm lut（支持 gtm 时）
uniform bool uEnableGTMCurve;

in vec2 vTexCoords;
out vec4 vFragColor;

const float oetfHlg_a = 0.17883277;
const float oetfHlg_b = 0.28466892;
const float oetfHlg_c = 0.55991073;
const float oetfHlg_threshold = 0.08333333;
const float oetfHlgInv_a = 5.59181631;
const float oetfHlgInv_b = 0.28466892;
const float oetfHlgInv_c = 0.55991073;

float oetfHlg(float x) {
    if (x > oetfHlg_threshold) {
        return oetfHlg_a * log(12.0 * x - oetfHlg_b) + oetfHlg_c;
    } else if (x < 0.0) {
        return 0.0;
    } else {
        return sqrt(3.0 * x);
    }
}

float oetfHlgInv(float src) {
    if (src <= 0.0) {
        return 0.0;
    } else if (src <= 0.5) {
        return src * src * 0.33333333;
    } else {
        return (exp((src - oetfHlgInv_c) * oetfHlgInv_a) + oetfHlgInv_b) * 0.08333333;
    }
}

void main() {
    if (uIsOesTexture) {
        yuvCscStandardEXT conv_standard = itu_601_full_range;
        vec4 originData = texture(uTextureOES, vTexCoords);
        vec3 yuv = mix(originData.xyz, originData.xzy, float(uReverseUV));
        vFragColor = vec4(yuv_2_rgb(yuv, conv_standard), 1.0);
    } else {
        vFragColor = texture(uTexture2D, vTexCoords);
    }

    if (uNeedHdrTransform) {
        vFragColor.rgb = clamp(vFragColor.rgb, 0.0, 1.0);
        vFragColor.r = texelFetch(uTransformTexture, ivec2(vFragColor.r * 1023.f, 0), 0).r;
        vFragColor.g = texelFetch(uTransformTexture, ivec2(vFragColor.g * 1023.f, 0), 0).r;
        vFragColor.b = texelFetch(uTransformTexture, ivec2(vFragColor.b * 1023.f, 0), 0).r;

        if (uEnableGTMCurve) {
            vFragColor.rgb = clamp(vFragColor.rgb, 0.f, 1.f);
            // de-hlg
            vec3 deHlgColor = vec3(0.0);
            deHlgColor.r = clamp(oetfHlgInv(vFragColor.r), 0.f, 1.f);
            deHlgColor.g = clamp(oetfHlgInv(vFragColor.g), 0.f, 1.f);
            deHlgColor.b = clamp(oetfHlgInv(vFragColor.b), 0.f, 1.f);

            // apply gtm
            float gray = 0.2627 * deHlgColor.r + 0.6780 * deHlgColor.g + 0.0593 * deHlgColor.b;
            // 查 gtm 表（uTransformTexture 第 1 行）
            float gain = texelFetch(uTransformTexture, ivec2(int(gray * 1023.0f), 1), 0).r;
            deHlgColor *= gain;

            // apply oetfHlg
            vFragColor.r = clamp(oetfHlg(deHlgColor.r), 0.f, 1.f);
            vFragColor.g = clamp(oetfHlg(deHlgColor.g), 0.f, 1.f);
            vFragColor.b = clamp(oetfHlg(deHlgColor.b), 0.f, 1.f);
        }
    }

    if (uNeedLut) {
        vec3 scale  = vec3((uLutSize-1.0f)/uLutSize, (uLutSize-1.0f)/uLutSize, (uLutSize-1.0f)/uLutSize);
        vec3 offset = vec3(0.5/uLutSize, 0.5/uLutSize, 0.5/uLutSize);

        vFragColor.rgb *= scale;
        vFragColor.rgb += offset;
        vFragColor.rgb = texture(uLut3dTexture, vFragColor.rgb).rgb;
    }
}
