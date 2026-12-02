#version 300 es

precision mediump float;

in vec2 vTexCoords;
uniform float uAlpha;
uniform sampler2D uTextureBlur;
uniform sampler2D uTextureAnimBlur;
uniform sampler2D uTexturePreview;
uniform float uBlurRadius[9];
uniform vec2 uTexelSize;
uniform int uInitialBlurRadius;
uniform bool uIsHdr;
uniform float uGridLineAlpha;
uniform float uGridLineThickness;

out vec4 FragColor;

const vec4 LINE_COLOR = vec4(1.0, 1.0, 1.0, 0.5);

vec3 convertSdr2Hdr(vec3 srgb) {
    return srgb * (203.0 / 1000.0);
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

vec3 OotfHlgInv(vec3 src) {
    float y = 0.2627 * src.r + 0.6780 * src.g + 0.0593 * src.b;
    return (y == 0.0) ? vec3(0.0) : src * pow(y, -1.0 / 6.0);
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

vec3 linear2Hlg(vec3 src) {
    return OetfHlg(OotfHlgInv(src));
}

vec4 applySdr2Hdr(vec4 srcColor) {
    if (!uIsHdr) {
        return srcColor;
    }

    // srgb to linear
    vec3 linearSdrRgb = srgb2Linear(srcColor.rgb);
    // linear sdr rgb to hdr (sdr = 1/5 hdr)
    vec3 linearHdrRgb = convertSdr2Hdr(linearSdrRgb);
    // linear to hlg
    vec3 hlgRgb = linear2Hlg(linearHdrRgb);

    return vec4(hlgRgb, srcColor.a);
}

void drawLine(vec2 texelPos, vec2 center) {
    float halfLineThickness = uGridLineThickness / 2.0;
    float fadeRange = halfLineThickness;
    float lineColorFactor = 0.0;

    if (texelPos.x >= (center.x - fadeRange) && texelPos.x <= (center.x + fadeRange)) {
        lineColorFactor = uGridLineAlpha;
    }
    else if ((texelPos.x <= center.x) && (texelPos.y >= (center.y - fadeRange)) && (texelPos.y <= (center.y + fadeRange))) {
        lineColorFactor = uGridLineAlpha;
    }
    else if ((texelPos.y >= center.y) && (texelPos.x >= (center.x / 2.0 - fadeRange) && texelPos.x <= (center.x / 2.0 + fadeRange))) {
        lineColorFactor = uGridLineAlpha;
    }
    else if ((texelPos.x <= center.x / 2.0) && (texelPos.y >= (center.y * 1.5 - fadeRange)) && (texelPos.y <= (center.y * 1.5 + fadeRange))) {
        lineColorFactor = uGridLineAlpha;
    }
    else if ((texelPos.y >= center.y * 1.5) && (texelPos.x >= (center.x / 4.0 - fadeRange) && texelPos.x <= (center.x / 4.0 + fadeRange))) {
        lineColorFactor = uGridLineAlpha;
    }
    else if ((texelPos.x <= center.x / 2.0) && (texelPos.x >= center.x / 4.0) && (texelPos.y >= (center.y * 1.75 - fadeRange)) && (texelPos.y <= (center.y * 1.75 + fadeRange))) {
        lineColorFactor = uGridLineAlpha;
    }
    else if ((texelPos.y >= center.y * 1.75) && (texelPos.x >= (center.x * 3.0 / 8.0 - fadeRange) && texelPos.x <= (center.x * 3.0 / 8.0 + fadeRange))) {
        lineColorFactor = uGridLineAlpha;
    }
    else if ((texelPos.x <= center.x / 2.0) && (texelPos.x >= center.x * 3.0 / 8.0) && (texelPos.y >= (center.y * 1.875 - fadeRange)) && (texelPos.y <= (center.y * 1.875 + fadeRange))) {
        lineColorFactor = uGridLineAlpha;
    }

    lineColorFactor *= uGridLineAlpha;
    FragColor = mix(FragColor, applySdr2Hdr(LINE_COLOR), lineColorFactor);
}

void main() {
    vec2 texelPos = vTexCoords * uTexelSize;
    vec2 center = uTexelSize / 2.0;
    vec4 blurColor = texture(uTextureBlur, vTexCoords);
    vec4 blurAnimColor = texture(uTextureAnimBlur, vTexCoords);
    vec4 previewColor = texture(uTexturePreview, vTexCoords);
    int radius;

    if (texelPos.x > center.x) {//block 8
        radius = int(uBlurRadius[8]);
    }
    else if (texelPos.y < center.y) { //block 7
        radius = int(uBlurRadius[7]);
    }
    else if (texelPos.x > center.x / 2.0) { //block 6
        radius = int(uBlurRadius[6]);
    }
    else if (texelPos.y < center.y * 3.0 / 2.0) { //block 5
        radius = int(uBlurRadius[5]);
    }
    else if (texelPos.x < center.x / 4.0) { //block 4
        radius = int(uBlurRadius[4]);
    }
    else if (texelPos.y < center.y * 7.0 / 4.0) { //block 3
        radius = int(uBlurRadius[3]);
    }
    else if (texelPos.x < center.x * 3.0 / 8.0) { //block 2
        radius = int(uBlurRadius[2]);
    }
    else if (texelPos.y < center.y * 15.0 / 8.0) { //block 1
        radius = int(uBlurRadius[1]);
    } else { //block 0
        radius = int(uBlurRadius[0]);
    }

    if (radius > 0 && radius < uInitialBlurRadius) {
        FragColor = blurAnimColor;
    } else if (radius == 0) {
        FragColor = previewColor;
    } else {
        FragColor = blurColor;
    }

    drawLine(texelPos, center);
}
