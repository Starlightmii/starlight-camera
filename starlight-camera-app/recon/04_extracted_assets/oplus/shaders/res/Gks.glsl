#version 300 es

precision mediump float;
uniform vec4 uColor;
in vec2 vTexCoords;

uniform vec2 uRectCenter;  // 圆角矩形中心坐标
uniform vec2 uRectSize;    // 矩形尺寸（宽/高）
uniform float uCornerRadius; // 圆角半径
uniform float uHdrSdrRatio;
uniform vec4 uColorArrayVec;// 颜色rgba
uniform bool uHdrColorMask;

const vec4 u_color = vec4(0, 0, 0, 0);
const float E = 2.718281828459045;
const float base = -0.239;
const float n = 4.926108f; // HLG_PEAK_LUMINANCE_NITS(1000.f) / SDR_WHITE_NITS(203.0f)
const float gainFactor = 0.627258f; // log(2.f) * 2.3f;
out vec4 FragColor;

float udRoundBox(in vec2 distFromCenter, in vec2 halfSize, in float cornerRadius){
    float t = length(max(abs(distFromCenter) - (halfSize - cornerRadius), 0.0)) - cornerRadius;

    return smoothstep(-1.0, 1.0, t);
}

void drawRect(vec4 color) {
    vec2 xy = gl_FragCoord.xy - uRectCenter.xy;
    float p = udRoundBox(xy, uRectSize.xy * 0.5, uCornerRadius);
    FragColor = mix(u_color, color, p);
}

vec3 srgb2Linear(vec3 srgb) {
    const float a = 1.0550107189475866;
    const float c = 12.92;
    const float d = 0.0030412825601275209;
    const float e = -0.0550107189475866;
    const float g = 2.4;

    return vec3(
    (srgb.r < c * d) ? srgb.r / c : pow((srgb.r - e) / a, g),
    (srgb.g < c * d) ? srgb.g / c : pow((srgb.g - e) / a, g),
    (srgb.b < c * d) ? srgb.b / c : pow((srgb.b - e) / a, g)
    );
}

vec3 convertSdr2Hdr(vec3 srgb) {
    return srgb * (203.0 / 1000.0);
}

vec3 OetfHlg(vec3 x) {
    const float a = 0.17883277;
    const float b = 0.28466892;
    const float c = 0.55991073;

    return vec3(
    (x.r <= 1.0 / 12.0) ? sqrt(3.0 * x.r) : a * log(12.0 * x.r - b) + c,
    (x.g <= 1.0 / 12.0) ? sqrt(3.0 * x.g) : a * log(12.0 * x.g - b) + c,
    (x.b <= 1.0 / 12.0) ? sqrt(3.0 * x.b) : a * log(12.0 * x.b - b) + c
    );
}

vec3 OotfHlgInv(vec3 src) {
    float y = 0.2627 * src.r + 0.6780 * src.g + 0.0593 * src.b;
    return (y == 0.0) ? vec3(0.0) : src * pow(y, -1.0 / 6.0);
}

vec3 linear2Hlg(vec3 src) {
    return OetfHlg(OotfHlgInv(src));
}

void main() {
    if (uHdrColorMask) {
        float ratio = clamp(uHdrSdrRatio, 1.0, 5.0);
        vec3 linearSdrRgb = srgb2Linear(uColorArrayVec.rgb);
        vec3 linearHdrRgb = convertSdr2Hdr(linearSdrRgb);

        vec3 gainMask = vec3(0.0);
        gainMask.r = log(linearHdrRgb.r / (linearSdrRgb.r + 0.00001) * n) * gainFactor;
        gainMask.g = log(linearHdrRgb.g / (linearSdrRgb.g + 0.00001) * n) * gainFactor;
        gainMask.b = log(linearHdrRgb.b / (linearSdrRgb.b + 0.00001) * n) * gainFactor;
        gainMask = clamp(gainMask, 0.0, 1.0);

        vec3 linearHdrColor = linearSdrRgb * pow(vec3(ratio), gainMask) / ratio;
        vec4 finalColor = vec4(linear2Hlg(linearHdrColor), uColorArrayVec.a);
        drawRect(finalColor);
    } else {
        drawRect(uColorArrayVec);
    }
}