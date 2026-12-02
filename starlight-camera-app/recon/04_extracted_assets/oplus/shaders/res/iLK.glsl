#version 300 es
#extension GL_EXT_YUV_target: require
precision highp float;
in vec2 vSharedTexCoord;
uniform sampler2D uTexture;
uniform bool uReverseUV;
// 颜色转换模式（默认 0，沿用原行为，避免影响其他调用者）：
//   0 - BT.601 + Full Range (原默认)
//   1 - BT.2020 NCL + Limited Range，匹配 HDR 编码器声明 (BT2020|HLG|LIMITED)
uniform int uColorMode;
layout (yuv) out vec4 outColor;

const vec3 COEF_Y_BT2020 = vec3(0.2627, 0.6780, 0.0593);
// 10bit Limited Range 归一化（Y:64..940, Cb/Cr:64..960，512 居中）
const float Y_SCALE  = 876.0 / 1023.0;
const float Y_OFFSET =  64.0 / 1023.0;
const float C_SCALE  = 896.0 / 1023.0;
const float C_OFFSET = 512.0 / 1023.0;

vec3 rgb_2_yuv_bt2020_limited(vec3 rgb) {
    float Yp = dot(rgb, COEF_Y_BT2020);
    float Cb = (rgb.b - Yp) / 1.8814;
    float Cr = (rgb.r - Yp) / 1.4746;
    return vec3(Yp * Y_SCALE + Y_OFFSET,
                Cb * C_SCALE + C_OFFSET,
                Cr * C_SCALE + C_OFFSET);
}

void main() {
    vec3 rgb = texture(uTexture, vSharedTexCoord).rgb;
    vec3 yuv;

    if (uColorMode == 1) {
        yuv = rgb_2_yuv_bt2020_limited(rgb);
    } else {
        yuvCscStandardEXT conv_standard = itu_601_full_range;
        yuv = rgb_2_yuv(rgb, conv_standard);
    }

    outColor = vec4(yuv, 1.0);
}