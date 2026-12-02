#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require

precision mediump float;
precision mediump sampler3D;
in vec2 vTextureCoord;
uniform float uAlpha;
uniform sampler2D uTextureSampler;
uniform samplerExternalOES uTextureSamplerOES;
uniform bool uIsTextureOES;
uniform sampler3D uLut3dTexture;

// 1024 x 6
// 0: srgbToLinearCurve 1: oetfHlgInvCurve 2: ootfHlgCurve 3: ootfHlgInvCurve
// 4: gammaCurve 5: gtmCurve
uniform sampler2D uTransformCurve;
uniform bool uEnableGTMCurve;

out vec4 vFragColor;

const float oetfHlg_a = 0.17883277;
const float oetfHlg_b = 0.28466892;
const float oetfHlg_c = 0.55991073;
const float oetfHlg_threshold = 0.08333333;
const float oetfHlgInv_a = 5.59181631f;
const float oetfHlgInv_b = 0.28466892f;
const float oetfHlgInv_c = 0.55991073f;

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
    if (src <= 0.f) {
        return 0.f;
    } else if (src <= 0.5f) {
        return src * src * 0.33333333f;
    } else {
        return (exp((src - oetfHlgInv_c) * oetfHlgInv_a) + oetfHlgInv_b) * 0.08333333f;
    }
}

void main() {
    vec3 sdrColor = vec3(0.0);
    if (uIsTextureOES) {
        sdrColor = texture(uTextureSamplerOES, vTextureCoord).rgb;
    } else {
        sdrColor = texture(uTextureSampler, vTextureCoord).rgb;
    }
    sdrColor = clamp(sdrColor * 1023.0, 0.0, 1023.0);

    vec3 hdrColor = vec3(0.0);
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

    vFragColor.rgb = texture(uLut3dTexture, hdrColor.rgb).rgb;
    vFragColor.a = uAlpha;
}

