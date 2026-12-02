#version 300 es

precision mediump float;

in vec2 vTexCoords;
uniform sampler2D uTexture2D;

uniform float uBlurRadius;
uniform vec2 uDirection;       // 模糊方向（(1,0)=横向, (0,1)=纵向）
uniform float uSigma;          // 标准差（控制模糊强度）
uniform vec2 uTexelSize;       // 单个像素大小（1/width, 1/height）

out vec4 FragColor;

// 计算高斯权重
float gaussian(float x, float sigma) {
    return exp(-(x * x) / (2.0 * sigma * sigma)) / (sqrt(2.0 * 3.1415926) * sigma);
}

vec3 blurProcess() {
    if (uBlurRadius < 2.0) {
        return texture(uTexture2D, vTexCoords).rgb;
    }

    vec3 result = vec3(0.0);
    float totalWeight = 0.0;

    for (float i = -uBlurRadius; i <= uBlurRadius; i++) {
        float weight = gaussian(i, uSigma);
        vec2 offset = uDirection * i * uTexelSize;
        result += texture(uTexture2D, vTexCoords + offset).rgb * weight;
        totalWeight += weight;
    }

    return result / totalWeight;
}

void main() {
    FragColor = vec4(blurProcess(), 1.0);
}