#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require

precision mediump float;
precision mediump sampler3D;
in vec2 vTexCoords;
uniform sampler2D uTextureSampler;
uniform samplerExternalOES uTextureSamplerOES;
uniform bool uIsTextureOES;
uniform bool uEnableLut;
uniform sampler3D uLut3dTexture;
uniform bool uIsUpperTransform;
uniform bool uEnableColorTransform;
uniform bool uEnableGTMCurve;
uniform float uHdrSdrRatio;

uniform bool uNeedLut3dP3ToBt2020;
uniform sampler3D uP3ToBt2020Lut3dTexture;

// 1024 x 6
// 0: srgbToLinearCurve 1: oetfHlgInvCurve 2: ootfHlgCurve 3: ootfHlgInvCurve
// 4: gammaCurve 5: gtmCurve
uniform sampler2D uTransformCurve;

layout(location = 0) out vec4 outColor0; // sdr
layout(location = 1) out vec4 outColor1; // gain
layout(location = 2) out vec4 outColor2; // hdr
layout(location = 3) out vec4 outColor3; // bt2020

const float n = 4.926108f; // HLG_PEAK_LUMINANCE_NITS(1000.f) / SDR_WHITE_NITS(203.0f)
const float gainFactor = 0.627258f; // log(2.f) * 2.3f;
const float oetfHlg_a = 0.17883277;
const float oetfHlg_b = 0.28466892;
const float oetfHlg_c = 0.55991073;
const float oetfHlg_threshold = 0.08333333;
const float ootfHlgInv_pow = -0.16666666;

const float oetfHlgInv_a = 5.59181631f;
const float oetfHlgInv_b = 0.28466892f;
const float oetfHlgInv_c = 0.55991073f;

float oetfHlg(float x) {
    if ( x > oetfHlg_threshold) {
        return oetfHlg_a * log(12.0 * x - oetfHlg_b) + oetfHlg_c;
    } else if (x < 0.0) {
        return 0.0;
    } else {
        return sqrt(3.0 * x);
    }
}

float oetfHlgInv(float src) {
    if (src <= 0.f) {
        return 0.f;
    } else if (src <= 0.5f) {
        return src * src * 0.33333333f;
    } else {
        return (exp((src - oetfHlgInv_c) * oetfHlgInv_a) + oetfHlgInv_b) * 0.08333333f;
    }
}

vec3 getInputColor() {
    if (uIsTextureOES) {
        return texture(uTextureSamplerOES, vTexCoords).rgb;
    } else {
        return texture(uTextureSampler, vTexCoords).rgb;
    }
}

void main() {
    vec3 sdrColor = vec3(0.0);
    vec3 hdrColor = vec3(0.0);
    // get hdrColor and sdrColor
    if (uIsUpperTransform) {
        sdrColor = getInputColor();
        sdrColor = clamp(sdrColor * 1023.0, 0.0, 1023.0);

        hdrColor.r = texelFetch(uTransformCurve, ivec2(sdrColor.r, 4), 0).r;
        hdrColor.g = texelFetch(uTransformCurve, ivec2(sdrColor.g, 4), 0).r;
        hdrColor.b = texelFetch(uTransformCurve, ivec2(sdrColor.b, 4), 0).r;

        if (uEnableGTMCurve) {
            hdrColor = clamp(hdrColor, 0.f, 1.f);
            // de-hlg
            vec3 deHlgColor = vec3(0.0);
            deHlgColor.r = clamp(oetfHlgInv(hdrColor.r), 0.f, 1.f);
            deHlgColor.g = clamp(oetfHlgInv(hdrColor.g), 0.f, 1.f);
            deHlgColor.b = clamp(oetfHlgInv(hdrColor.b), 0.f, 1.f);

            // apply gtm
            float gray = 0.2627 * deHlgColor.r + 0.6780 * deHlgColor.g + 0.0593 * deHlgColor.b;
            // 查 gtm 表（uTransformCurve 第 5 行）
            float gain = texelFetch(uTransformCurve, ivec2(int(gray * 1023.0f), 5), 0).r;
            deHlgColor *= gain;

            // apply oetfHlg
            hdrColor.r = clamp(oetfHlg(deHlgColor.r), 0.f, 1.f);
            hdrColor.g = clamp(oetfHlg(deHlgColor.g), 0.f, 1.f);
            hdrColor.b = clamp(oetfHlg(deHlgColor.b), 0.f, 1.f);
        }

        hdrColor = clamp(hdrColor * 1023.0, 0.0, 1023.0);
    } else {
        hdrColor = getInputColor();
        if (uEnableLut) {
            sdrColor = texture(uLut3dTexture, hdrColor.rgb).rgb;
            hdrColor = clamp(hdrColor * 1023.0, 0.0, 1023.0);
        } else {
            hdrColor = clamp(hdrColor * 1023.0, 0.0, 1023.0);
            sdrColor.r = texelFetch(uTransformCurve, ivec2(hdrColor.r, 4), 0).r;
            sdrColor.g = texelFetch(uTransformCurve, ivec2(hdrColor.g, 4), 0).r;
            sdrColor.b = texelFetch(uTransformCurve, ivec2(hdrColor.b, 4), 0).r;
        }
        sdrColor = clamp(sdrColor * 1023.0, 0.0, 1023.0);
    }

    vec3 bt2020Hlg = vec3(0.0);
    vec3 gainMask = vec3(0.0);
    if (!uNeedLut3dP3ToBt2020 && uEnableColorTransform) {
        vec3 sdrLinear = vec3(0.0);
        sdrLinear.r = texelFetch(uTransformCurve, ivec2(sdrColor.r, 0), 0).r;
        sdrLinear.g = texelFetch(uTransformCurve, ivec2(sdrColor.g, 0), 0).r;
        sdrLinear.b = texelFetch(uTransformCurve, ivec2(sdrColor.b, 0), 0).r;

        vec3 hdrOetfHlgInv = vec3(0.0);
        hdrOetfHlgInv.r = texelFetch(uTransformCurve, ivec2(hdrColor.r, 1), 0).r;
        hdrOetfHlgInv.g = texelFetch(uTransformCurve, ivec2(hdrColor.g, 1), 0).r;
        hdrOetfHlgInv.b = texelFetch(uTransformCurve, ivec2(hdrColor.b, 1), 0).r;

        // ootfHlg
        highp float gray = 0.2627 * hdrOetfHlgInv.r + 0.6780 * hdrOetfHlgInv.g + 0.0593 * hdrOetfHlgInv.b;
        highp float grayPow = pow(gray, 0.2f);
        highp vec3 hdrLinearHP = hdrOetfHlgInv * grayPow;
        highp vec3 sdrLinearHP = sdrLinear;

        // 使用 HDR 线性空间的颜色信息来恢复 SDR 的颜色
        // 1. 计算 HDR 线性空间的亮度
        highp float hdr_lin_y = 0.2627 * hdrLinearHP.r + 0.6780 * hdrLinearHP.g + 0.0593 * hdrLinearHP.b;

        // 2. 计算 sdrLinear (从 sdrColor 转换来的线性空间) 的亮度
        highp float toneY = 0.2627 * sdrLinearHP.r + 0.6780 * sdrLinearHP.g + 0.0593 * sdrLinearHP.b;

        // 3. 计算新的 SDR 线性空间：使用 HDR 的颜色信息，但使用 SDR 的亮度
        highp float ratio = toneY / (hdr_lin_y + 1e-5);
        sdrLinearHP = hdrLinearHP * ratio;
        sdrLinear = clamp(sdrLinearHP, 0.0, 1.0);

        vec3 hdrLinear = hdrLinearHP;
        gainMask.r = (hdrLinear.r > 0.00001) ? log(hdrLinear.r / (sdrLinear.r + 0.00001) * n) * gainFactor : 0.0;
        gainMask.g = (hdrLinear.g > 0.00001) ? log(hdrLinear.g / (sdrLinear.g + 0.00001) * n) * gainFactor : 0.0;
        gainMask.b = (hdrLinear.b > 0.00001) ? log(hdrLinear.b / (sdrLinear.b + 0.00001) * n) * gainFactor : 0.0;
        gainMask = clamp(gainMask, 0.0, 1.0);

        hdrLinear = sdrLinear * pow(vec3(uHdrSdrRatio), gainMask) / uHdrSdrRatio;

        vec3 bt2020 = vec3(0.0);
        bt2020.r = 0.7538f * hdrLinear.r + 0.1986f * hdrLinear.g + 0.0476f * hdrLinear.b;
        bt2020.g = 0.0457f * hdrLinear.r + 0.9418f * hdrLinear.g + 0.0125f * hdrLinear.b;
        bt2020.b = -0.0012f * hdrLinear.r + 0.0176f * hdrLinear.g + 0.9836f * hdrLinear.b;
        hdrLinear.rgb = clamp(bt2020, 0.f, 1.f);

        // ootfHlgInv
        vec3 ootfHlgInv = vec3(0.0);
        float grayOotfHlgInv = 0.2627 * hdrLinear.r + 0.6780 * hdrLinear.g + 0.0593 * hdrLinear.b;
        float grayPowOotfHlgInv = pow(grayOotfHlgInv, ootfHlgInv_pow);
        ootfHlgInv = hdrLinear * grayPowOotfHlgInv;

        bt2020Hlg.r = clamp(oetfHlg(ootfHlgInv.r), 0.f, 1.f);
        bt2020Hlg.g = clamp(oetfHlg(ootfHlgInv.g), 0.f, 1.f);
        bt2020Hlg.b = clamp(oetfHlg(ootfHlgInv.b), 0.f, 1.f);
    } else if (!uNeedLut3dP3ToBt2020) {
        vec3 sdrLinear = vec3(0.0);
        sdrLinear.r = texelFetch(uTransformCurve, ivec2(sdrColor.r, 0), 0).r;
        sdrLinear.g = texelFetch(uTransformCurve, ivec2(sdrColor.g, 0), 0).r;
        sdrLinear.b = texelFetch(uTransformCurve, ivec2(sdrColor.b, 0), 0).r;

        vec3 hdrOetfHlgInv = vec3(0.0);
        hdrOetfHlgInv.r = texelFetch(uTransformCurve, ivec2(hdrColor.r, 1), 0).r;
        hdrOetfHlgInv.g = texelFetch(uTransformCurve, ivec2(hdrColor.g, 1), 0).r;
        hdrOetfHlgInv.b = texelFetch(uTransformCurve, ivec2(hdrColor.b, 1), 0).r;

        // ootfHlg
        float gray = 0.2627 * hdrOetfHlgInv.r + 0.6780 * hdrOetfHlgInv.g + 0.0593 * hdrOetfHlgInv.b;
        float grayPow = texelFetch(uTransformCurve, ivec2(int(gray * 1023.f), 2), 0).r;
        vec3 hdrLinear = hdrOetfHlgInv * grayPow;

        gainMask.r = (hdrLinear.r > 0.00001) ? log(hdrLinear.r / (sdrLinear.r + 0.00001) * n) * gainFactor : 0.0;
        gainMask.g = (hdrLinear.g > 0.00001) ? log(hdrLinear.g / (sdrLinear.g + 0.00001) * n) * gainFactor : 0.0;
        gainMask.b = (hdrLinear.b > 0.00001) ? log(hdrLinear.b / (sdrLinear.b + 0.00001) * n) * gainFactor : 0.0;
        gainMask = clamp(gainMask, 0.0, 1.0);

        hdrLinear = sdrLinear * pow(vec3(uHdrSdrRatio), gainMask) / uHdrSdrRatio;

        vec3 bt2020 = vec3(0.0);
        bt2020.r = 0.7538f * hdrLinear.r + 0.1986f * hdrLinear.g + 0.0476f * hdrLinear.b;
        bt2020.g = 0.0457f * hdrLinear.r + 0.9418f * hdrLinear.g + 0.0125f * hdrLinear.b;
        bt2020.b = -0.0012f * hdrLinear.r + 0.0176f * hdrLinear.g + 0.9836f * hdrLinear.b;
        hdrLinear.rgb = clamp(bt2020, 0.f, 1.f);

        // ootfHlgInv
        vec3 ootfHlgInv = vec3(0.0);
        gray = 0.2627 * hdrLinear.r + 0.6780 * hdrLinear.g + 0.0593 * hdrLinear.b;
        grayPow = pow(gray, ootfHlgInv_pow);
        ootfHlgInv = hdrLinear * grayPow;

        bt2020Hlg.r = clamp(oetfHlg(ootfHlgInv.r), 0.f, 1.f);
        bt2020Hlg.g = clamp(oetfHlg(ootfHlgInv.g), 0.f, 1.f);
        bt2020Hlg.b = clamp(oetfHlg(ootfHlgInv.b), 0.f, 1.f);
    } else {
        bt2020Hlg.rgb = texture(uP3ToBt2020Lut3dTexture, clamp(hdrColor / 1023.0, 0.0, 1.0)).rgb;
    }

    outColor0.rgb = clamp(sdrColor / 1023.0, 0.0, 1.0);
    outColor0.a = 1.0;

    outColor1.rgb = gainMask;
    outColor1.a = 1.0;

    if (uIsUpperTransform) {
        outColor2.rgb = clamp(hdrColor / 1023.0, 0.0, 1.0);
        outColor1.a = 1.0;
    }

    outColor3.rgb = bt2020Hlg.rgb;
    outColor3.a = 1.0;
}
