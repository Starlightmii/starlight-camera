#version 300 es
#extension GL_EXT_YUV_target: require
#extension GL_OES_texture_3D : enable

precision mediump float;
precision mediump sampler3D;

uniform __samplerExternal2DY2YEXT uTextureOES;
uniform int uIsNv12;

uniform bool uNeedLut;
uniform float uLutSize;
uniform float uVigTable[221];
uniform int uVigSwitch;
uniform bool uVigProcessInLscAndSoft;
uniform float uAvgLuma;
uniform sampler3D uLut3dTexture;

uniform bool uNeedBasicTone;
uniform sampler3D uBasicToneLut3dTexture;
uniform float uBasicToneLutSize;

uniform bool uIsOesTexture;
uniform sampler2D uTexture2D;

// [palette] T-APP-16 v7：实况视频 HDR 上转所需 uniform（与 eis_warp_renderer_frag_3dlut.glsl 同源）。
// Java 侧 GLRenderer.uploadTransformTexture 已为本 shader 绑定；uTransformTexture 第 0 行=hdr transform lut，第 1 行=gtm lut。
uniform bool uNeedHdrTransform;
uniform sampler2D uTransformTexture;
uniform bool uEnableGTMCurve;


mat3 bt601Ycc2Rgb = mat3(
1.0,          1.0,       1.0,
0.0,     -0.34486,  1.771484,
1.40144, -0.71462,       0.0);

mat3 bt601Rgb2Ycc = mat3(
0.29928,   -0.168736,        0.5,
0.586914,   -0.331264,  -0.418688,
0.114258,         0.5,  -0.081312);

in vec2 vTexCoords;
out vec4 vFragColor;

vec4 apply3DLut(sampler3D lutTexture, float lutSize, vec4 srcColor, bool needLut) {
    vec4 finalColor = srcColor;

    if (needLut) {
        vec3 scale  = vec3((lutSize-1.0f)/lutSize, (lutSize-1.0f)/lutSize, (lutSize-1.0f)/lutSize);
        vec3 offset = vec3(0.5/lutSize, 0.5/lutSize, 0.5/lutSize);

        finalColor.rgb *= scale;
        finalColor.rgb += offset;

        finalColor.rgb = texture(lutTexture, finalColor.rgb).rgb;
    }

    return finalColor;
}

mediump float getGain(vec2 coord) {
    int xIndex = int(floor(coord.x * 16.0f));
    xIndex = clamp(xIndex, 0, 15);
    int yIndex = int(floor(coord.y * 12.0f));
    yIndex = clamp(yIndex, 0, 11);
    float weightx = (coord.x * 16.0f) - float(xIndex);
    float weighty = (coord.y * 12.0f) - float(yIndex);
    float pt0 = uVigTable[yIndex * 17 + xIndex];
    float pt1 = uVigTable[yIndex * 17 + xIndex + 1];
    float pt2 = uVigTable[(yIndex + 1) * 17 + xIndex];
    float pt3 = uVigTable[(yIndex + 1) * 17 + xIndex + 1];
    return pt0*(1.0f-weightx)*(1.0f-weighty) + pt1*(weightx)*(1.0f-weighty) + pt2*(1.0f-weightx)*weighty + pt3*weightx*weighty;
}

vec4 applyVig(vec4 srcColor) {
    vec4 finalColor = srcColor;

    if (uVigSwitch > 0) {
        finalColor.xyz = bt601Rgb2Ycc * srcColor.rgb + vec3(0.0f, 0.5f, 0.5f);
        float gain;

        if (uVigProcessInLscAndSoft) {
            gain = pow(getGain(vTexCoords), 2.0f);
        } else {
            gain = mix(1.0, getGain(vTexCoords), clamp((uAvgLuma-15.0)/15.0, 0.0, 1.0));
            gain = pow(gain, 2.0f);
        }

        float base = 1.0f - finalColor.x;
        float offest = pow(base, gain);
        finalColor.x = 1.0f - offest;
        finalColor.rgb = bt601Ycc2Rgb * (finalColor.xyz - vec3(0.0f, 0.5f, 0.5f));
    }

    return finalColor;
}

// [palette] T-APP-16 v7：HLG OETF 及其逆函数（移植自 eis_warp_renderer_frag_3dlut.glsl）。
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
    vec4 textureColor;
    vec3 yuv;
    yuvCscStandardEXT conv_standard = itu_601_full_range;

    if (uIsOesTexture) {
        vec4 originData = texture(uTextureOES, vTexCoords);
        textureColor = vec4(bt601Ycc2Rgb * (originData.xyz - vec3(0.0f, 0.5f, 0.5f)), 1.0);
    } else {
        textureColor = texture(uTexture2D, vTexCoords);
    }

    vec4 tempColor = apply3DLut(uBasicToneLut3dTexture, uBasicToneLutSize, textureColor, uNeedBasicTone);
    vFragColor = applyVig(tempColor);

    // [palette] T-APP-16 v9：实况视频 HDR 上转（SDR→HLG）+ 逐帧 GTM，**上移到色域 3D LUT 之前**。
    // 根因：uLut3dTexture 为 LUT_TYPE_P3_TO_BT2020 色域 LUT，按 HLG 编码域烘制（参考
    // eis_warp_renderer_frag_3dlut.glsl 即在 HLG 上转之后才查它）。v7 把 SDR 值喂给它 → 色相偏 → 偏粉。
    // 故先在 basicTone/vig（SDR 域）后完成上转，再让色域 LUT 作用在 HLG 域，与滤镜/大师参考链一致。
    // 大师 combine 已把 HLG 烘进 LUT，其 hdrTransformData 为 null（uNeedHdrTransform=0，跳过本块）；
    // 仅调色盘实况视频 warp 命中（uNeedHdrTransform=1），预览/封面走各自链路不受影响。
    if (uNeedHdrTransform) {
        vFragColor.rgb = clamp(vFragColor.rgb, 0.0, 1.0);
        vFragColor.r = texelFetch(uTransformTexture, ivec2(vFragColor.r * 1023.f, 0), 0).r;
        vFragColor.g = texelFetch(uTransformTexture, ivec2(vFragColor.g * 1023.f, 0), 0).r;
        vFragColor.b = texelFetch(uTransformTexture, ivec2(vFragColor.b * 1023.f, 0), 0).r;

        if (uEnableGTMCurve) {
            vFragColor.rgb = clamp(vFragColor.rgb, 0.f, 1.f);
            // de-hlg 回到线性域
            vec3 deHlgColor = vec3(0.0);
            deHlgColor.r = clamp(oetfHlgInv(vFragColor.r), 0.f, 1.f);
            deHlgColor.g = clamp(oetfHlgInv(vFragColor.g), 0.f, 1.f);
            deHlgColor.b = clamp(oetfHlgInv(vFragColor.b), 0.f, 1.f);

            // 逐帧 GTM：按亮度查增益（uTransformTexture 第 1 行）
            float gray = 0.2627 * deHlgColor.r + 0.6780 * deHlgColor.g + 0.0593 * deHlgColor.b;
            float gain = texelFetch(uTransformTexture, ivec2(int(gray * 1023.0f), 1), 0).r;
            deHlgColor *= gain;

            // 重新 apply oetfHlg
            vFragColor.r = clamp(oetfHlg(deHlgColor.r), 0.f, 1.f);
            vFragColor.g = clamp(oetfHlg(deHlgColor.g), 0.f, 1.f);
            vFragColor.b = clamp(oetfHlg(deHlgColor.b), 0.f, 1.f);
        }
    }

    // [palette] T-APP-16 v9：色域 LUT（P3→BT2020）改为作用在 HLG 域（原 v7 在此块之前，已下移）。
    vFragColor = apply3DLut(uLut3dTexture, uLutSize, vFragColor, uNeedLut);
}
