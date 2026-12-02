#version 300 es

precision highp float;

// =================== 全屏 pass 输入 ===================
// 与 common_renderer_vert 共用：full-screen quad，本 shader 完全用 gl_FragCoord 定位元素。
uniform vec2 uViewportOffset;       // viewport 在窗口空间的左下角，像素
uniform vec2 uDisplaySize;          // viewport 宽高，像素

// =================== 可见性 ===================
uniform bool uShowIndicator;
uniform bool uIsInCircle;

// =================== 前三次构图引导箭头 ===================
// uGuideArrowMode=true 时去掉虚线，改为在实心圆与圆环之间的间隙中心绘制箭头，并沿方向轴做往返跳动；
// uArrowAnimOffset 是 Java 端每帧算好的沿方向轴位移（像素，正方向指向实心圆），停止态为 0。
uniform bool  uGuideArrowMode;
uniform float uArrowAnimOffset;

// =================== 实心圆 ===================
uniform vec2  uDotCenter;           // 实心圆"裸"中心（GL 坐标系，Y 上，已由 Java 侧翻转）
uniform float uDotRadius;
uniform vec4  uDotColor;
uniform vec4  uDotColorInCircle;

// =================== 圆环 ===================
uniform float uRingOuterRadius;
uniform float uRingStroke;
uniform vec4  uRingColor;
uniform vec4  uRingColorInCircle;

// =================== 虚线胶囊 ===================
uniform float uDashThickness;
uniform float uDashOn;
uniform float uDashOff;
uniform float uDashEndPadding;
uniform vec4  uDashColor;

// =================== 纸飞机箭头 ===================
uniform float uArrowLength;
uniform float uArrowHalfWidth;
uniform float uArrowNotchDepth;
uniform float uArrowDotGap;
uniform float uArrowRingGap;
uniform vec4  uArrowColor;

// =================== 描边阴影 ===================
// 对圆环、虚线胶囊、箭头和实心圆统一沿外缘扩展，不改变原有元素尺寸。
uniform float uStrokeShadowWidth;
uniform vec4  uStrokeShadowColor;

// =================== 动画时序（uTime 驱动）===================
// 所有时间字段以秒计；Java 侧统一用 SystemClock.elapsedRealtime() / 1000.0。
// 负值表示该动画未激活。
uniform float uTime;
uniform float uLockInStartTime;     // 吸附动画起始时间
uniform float uLockInDuration;
uniform vec2  uLockInStartPos;      // 吸附起点（GL 坐标系，Y 上）
uniform float uFadeStartTime;       // 锁定淡出起始时间
uniform float uFadeDuration;        // 0.2

// =================== 输出色域 ===================
// 预览 surface 为 HLG BT.2020 容器。uPreviewHdr=true 时把 sRGB 颜色经线性域映射到 BT.2020 基色，
// 再按 uHdrSdrRatio 把 sRGB SDR 白动态对齐到"HDR 峰值的 1/ratio"display-linear 位置，最后走
// HLG OOTF⁻¹ + OETF 编码。这样输出的物理亮度恒等于显示器当前的 SDR 白参考，屏幕亮度变化时
// indicator 亮度跟随 SDR 白同步缩放，不再出现"屏幕拉亮后偏暗"。
uniform bool uPreviewHdr;

// 实时 HDR/SDR 亮度比，对应 android.view.Display#getHdrSdrRatio()。Java 端按 [1.0, ~5.0] 范围
// 实时下发；1.0 表示当前屏幕亮度下 HDR peak 已等于 SDR 白（屏幕拉到最亮 / 不在 HDR brightening
// 状态），此时 indicator 直接输出 HLG 1.0；默认 1.0 保证未注入 supplier 时降级为 SDR 安全亮度。
uniform float uHdrSdrRatio;

// 跟踪 UI 亮度调试倍率。1.0 保持原亮度；HDR 下在线性显示域增益，SDR 下直接增益输出颜色。
uniform float uIndicatorBrightnessScale;

in vec2 vTexCoords;
out vec4 vFragColor;

const float AA_HALF_WIDTH_PX = 0.75;
const float HUGE = 1e6;

// ---------------- HDR helpers（沿用旧 shader）----------------
vec3 srgbToLinear(vec3 x) {
    const float a = 1.0550107189475866;
    const float c = 12.92;
    const float d = 0.0030412825601275209;
    const float e = -0.0550107189475866;
    const float g = 2.4;
    const float threshold = c * d;
    vec3 lower = x / c;
    vec3 higher = pow((x - e) / a, vec3(g));
    vec3 middle = step(vec3(0.0), x) * step(x, vec3(threshold));
    vec3 upper = step(vec3(threshold), x);

    return mix(lower * middle, higher, upper);
}

vec3 ootfHlgInv(vec3 src) {
    const vec3 weights = vec3(0.2627, 0.6780, 0.0593);
    const float tmpV = -1.0 / 6.0;
    float y = dot(src, weights);
    // 黑色描边的 y=0，pow(0, 负数) 未定义；先钳位再由 step 保持纯黑输出为 0。
    float factor = step(0.0001, y) * pow(max(y, 0.0001), tmpV);

    return src * factor;
}

vec3 oetfHlg(vec3 x) {
    const float a = 0.17883277;
    const float b = 0.28466892;
    const float c = 0.55991073;
    const float threshold = 1.0 / 12.0;
    vec3 sqrtPart = sqrt(3.0 * x);
    vec3 logPart  = a * log(12.0 * x - b) + c;
    vec3 isMiddle = step(vec3(0.0), x) * step(x, vec3(threshold));
    vec3 isUpper  = step(vec3(threshold), x);

    return mix(sqrtPart * isMiddle, logPart, isUpper);
}

vec3 linearToHLG(vec3 src) {
    return oetfHlg(ootfHlgInv(src));
}

// ---------------- HLG BT.2020 helpers ----------------
// 线性 sRGB（Rec.709 基色，D65 白点）→ 线性 BT.2020（Rec.2020 基色，D65 白点）。
// 矩阵来自 ITU-R BT.2087；D65→D65 色适应为 identity，每行和 = 1，故白色 (1,1,1) 保持不变。
vec3 linearSrgbToLinearBt2020(vec3 src) {
    return vec3(
        0.6274039 * src.r + 0.3292831 * src.g + 0.0433131 * src.b,
        0.0690973 * src.r + 0.9195404 * src.g + 0.0113623 * src.b,
        0.0163914 * src.r + 0.0880133 * src.g + 0.8955953 * src.b
    );
}

// ---------------- 形状 SDF ----------------
// 圆形 SDF：内负外正，绝对值 = 到边距离。
float sdCircle(vec2 p, vec2 c, float r) {
    return length(p - c) - r;
}

// 简单多边形 SDF（参考 Inigo Quilez）：内负外正，绝对值 = 到外边界距离。
// 适用于凹多边形；4 个顶点按 CCW 给出，对应纸飞机 tip → left → notch → right。
// 关键：相比"拆两个凸三角形再 min(sd1, sd2)"，本算法的 sd=0 只出现在真实外边界上，
// 不会在两三角形的共享边（tip-notch 接缝）误产生 AA 半透明缝隙。
float sdQuad(vec2 p, vec2 v0, vec2 v1, vec2 v2, vec2 v3) {
    vec2 vs[4];
    vs[0] = v0;
    vs[1] = v1;
    vs[2] = v2;
    vs[3] = v3;

    float d = dot(p - vs[0], p - vs[0]);
    float s = 1.0;

    for (int i = 0, j = 3; i < 4; j = i, i++) {
        vec2 e = vs[j] - vs[i];
        vec2 w = p     - vs[i];
        vec2 b = w - e * clamp(dot(w, e) / dot(e, e), 0.0, 1.0);
        d = min(d, dot(b, b));

        // 沿边 v[i]→v[j] 做奇偶交叉测试，决定 sign（CCW 凸 / 凹多边形均成立）。
        bvec3 cond = bvec3(p.y >= vs[i].y, p.y < vs[j].y, e.x * w.y > e.y * w.x);

        if (all(cond) || all(not(cond))) {
            s = -s;
        }
    }

    return s * sqrt(d);
}

// ---------------- AA 覆盖率 ----------------
float aaCoverage(float sd) {
    return 1.0 - smoothstep(-AA_HALF_WIDTH_PX, AA_HALF_WIDTH_PX, sd);
}

// 描边阴影仅占用元素外侧覆盖区；进入圆环后实心圆和圆环切换为橙色，不再绘制阴影。
vec4 drawShapeWithStrokeShadow(float shapeSd, vec4 fillColor, float alpha) {
    float fillCov = aaCoverage(shapeSd);
    float shadowWidth = uIsInCircle ? 0.0 : max(uStrokeShadowWidth, 0.0);
    float expandedCov = aaCoverage(shapeSd - shadowWidth);
    float shadowCov = max(expandedCov - fillCov, 0.0);
    float fillA = fillColor.a * alpha * fillCov;
    float shadowA = uStrokeShadowColor.a * alpha * shadowCov;

    return vec4(fillColor.rgb * fillA + uStrokeShadowColor.rgb * shadowA, fillA + shadowA);
}

// ---------------- 动画 ----------------
// 吸附动画期 dot 位置：DecelerateInterpolator 等价曲线 f = 1 - (1-t)^2。
vec2 computeDotPos(vec2 ringCenter) {
    if (!uIsInCircle) {
        return uDotCenter;
    }

    if (uLockInStartTime >= 0.0) {
        float dur = max(uLockInDuration, 1.0e-6);
        float t = clamp((uTime - uLockInStartTime) / dur, 0.0, 1.0);

        if (t < 1.0) {
            float f = 1.0 - (1.0 - t) * (1.0 - t);

            return mix(uLockInStartPos, ringCenter, f);
        }
    }

    return ringCenter;
}

// 锁定衔接淡出 alpha：fadeStartTime < 0 表示未激活，整体 alpha=1。
float computeFadeAlpha() {
    if (uFadeStartTime < 0.0) {
        return 1.0;
    }

    float dur = max(uFadeDuration, 1.0e-6);
    float t = clamp((uTime - uFadeStartTime) / dur, 0.0, 1.0);

    return 1.0 - t;
}

// ---------------- 元素绘制 ----------------
vec4 drawRing(vec2 p, vec2 ringCenter, float alpha) {
    float strokeRadius = uRingOuterRadius - uRingStroke * 0.5;
    float sd = sdCircle(p, ringCenter, strokeRadius);
    float shapeSd = abs(sd) - uRingStroke * 0.5;
    vec4 color = uIsInCircle ? uRingColorInCircle : uRingColor;

    return drawShapeWithStrokeShadow(shapeSd, color, alpha);
}

vec4 drawDot(vec2 p, vec2 dotCenter, float alpha) {
    float sd = sdCircle(p, dotCenter, uDotRadius);
    vec4 color = uIsInCircle ? uDotColorInCircle : uDotColor;

    return drawShapeWithStrokeShadow(sd, color, alpha);
}

vec4 drawDashedLine(vec2 p, vec2 ringCenter, vec2 dotCenter, float alpha) {
    if (uIsInCircle) {
        return vec4(0.0);
    }

    vec2 toDot = dotCenter - ringCenter;
    float dist = length(toDot);

    if (dist <= 0.0) {
        return vec4(0.0);
    }

    vec2 dir = toDot / dist;

    // 三次之后只画虚线、不再画箭头，因此虚线不再为箭头预留间隙，直接填满圆环与实心圆之间的整段。
    float dotSidePadding = uDashEndPadding;

    float minDist = uRingOuterRadius + uDotRadius + uDashEndPadding + dotSidePadding + uDashThickness;

    if (dist <= minDist) {
        return vec4(0.0);
    }

    float startOffset = uRingOuterRadius + uDashEndPadding;
    float endOffset   = uDotRadius + dotSidePadding;

    vec2 lineStart = ringCenter + dir * startOffset;
    vec2 lineEnd   = dotCenter  - dir * endOffset;
    float lineLen  = length(lineEnd - lineStart);

    if (lineLen <= 0.0) {
        return vec4(0.0);
    }

    // 轴向 axial = 沿 dir 方向到 lineStart 的距离；perp = 与 dir 垂直方向的距离。
    float axial = dot(p - lineStart, dir);

    if ((axial < -uDashThickness) || (axial > lineLen + uDashThickness)) {
        return vec4(0.0);
    }

    float perp = length((p - lineStart) - dir * axial);

    float period = uDashOn + uDashOff;
    float halfDashLen = uDashOn * 0.5;
    float halfThick = uDashThickness * 0.5;

    // 取相邻两个 dash 的最近距离，AA 过渡带跨过 dash 边界时不出现 1px 间断。
    float idx = floor(axial / period);
    float c0 = idx * period + halfDashLen;
    float c1 = c0 + period;

    float ax0 = max(abs(axial - c0) - halfDashLen, 0.0);
    float ax1 = max(abs(axial - c1) - halfDashLen, 0.0);

    float d0 = length(vec2(ax0, perp)) - halfThick;
    float d1 = length(vec2(ax1, perp)) - halfThick;

    // 中心落在 [0, lineLen] 之外的 dash 不绘制，避免向外延伸的圆头超出虚线区间。
    float v0 = (c0 < 0.0 || c0 > lineLen) ? HUGE : d0;
    float v1 = (c1 < 0.0 || c1 > lineLen) ? HUGE : d1;

    float sd = min(v0, v1);

    return drawShapeWithStrokeShadow(sd, uDashColor, alpha);
}

// 前三次构图引导箭头是否绘制：间隙（实心圆边界↔圆环边界）能放下箭头长度即绘制。
// 阈值判定（是否播放往返动画、位移大小）由 Java 端完成并通过 uArrowAnimOffset 下发，这里只做可见性。
bool shouldDrawGuideArrow(float dist) {
    if (uIsInCircle) {
        return false;
    }

    if (dist <= 0.0) {
        return false;
    }

    float boundaryDist = dist - uDotRadius - uRingOuterRadius;

    return boundaryDist >= uArrowLength;
}

// 引导箭头：以「实心圆边界与圆环边界之间的中点」为原点，叠加 uArrowAnimOffset 往返位移后居中绘制。
// 箭头 tip 指向实心圆，用单次凹四边形 SDF（tip → left → notch → right）绘制纸飞机轮廓。
vec4 drawGuideArrow(vec2 p, vec2 ringCenter, vec2 dotCenter, float alpha) {
    vec2 toDot = dotCenter - ringCenter;
    float dist = length(toDot);

    if (!shouldDrawGuideArrow(dist)) {
        return vec4(0.0);
    }

    vec2 dir = toDot / dist;
    vec2 perp = vec2(-dir.y, dir.x);

    // 沿 dir 从 ringCenter 起算：圆环边界在 uRingOuterRadius，实心圆边界在 dist - uDotRadius，取中点。
    float gapCenterAlong = (uRingOuterRadius + (dist - uDotRadius)) * 0.5 + uArrowAnimOffset;
    vec2 arrowCenter = ringCenter + dir * gapCenterAlong;

    vec2 tip   = arrowCenter + dir * (uArrowLength * 0.5);
    vec2 tail  = arrowCenter - dir * (uArrowLength * 0.5);
    vec2 left  = tail + perp * uArrowHalfWidth;
    vec2 right = tail - perp * uArrowHalfWidth;
    vec2 notch = tail + dir  * uArrowNotchDepth;

    float sd = sdQuad(p, tip, left, notch, right);

    return drawShapeWithStrokeShadow(sd, uArrowColor, alpha);
}

// 预乘 alpha 的 over：src + dst * (1 - src.a)
vec4 overBlend(vec4 dst, vec4 src) {
    return src + dst * (1.0 - src.a);
}

void main() {
    if (!uShowIndicator) {
        vFragColor = vec4(0.0);

        return;
    }

    vec2 p = gl_FragCoord.xy - uViewportOffset;
    vec2 ringCenter = uDisplaySize * 0.5;

    vec2 dotPos = computeDotPos(ringCenter);
    float fadeAlpha = computeFadeAlpha();

    if (fadeAlpha <= 0.0) {
        vFragColor = vec4(0.0);

        return;
    }

    vec4 ring  = drawRing(p, ringCenter, fadeAlpha);
    // 前三次构图引导模式：去掉虚线，改用间隙居中 + 往返跳动的箭头；三次之后只画虚线、不再画箭头。
    vec4 dash  = vec4(0.0);
    vec4 arrow = vec4(0.0);

    if (uGuideArrowMode) {
        arrow = drawGuideArrow(p, ringCenter, dotPos, fadeAlpha);
    } else {
        dash  = drawDashedLine(p, ringCenter, dotPos, fadeAlpha);
    }

    vec4 dotE  = drawDot(p, dotPos, fadeAlpha);

    // 从底到顶：ring → dashed → arrow → dot。实心圆压在最上层避免箭头尖端粘连。
    vec4 r = ring;
    r = overBlend(r, dash);
    r = overBlend(r, arrow);
    r = overBlend(r, dotE);

    if (uPreviewHdr && (r.a > 0.0001)) {
        // SDR 嵌入 HLG BT.2020 容器（动态 ratio 版）：
        // 1.反预乘, sRGB→linear sRGB（display-referred SDR，1.0 = 当前 SDR 白）
        // 2. Rec.709 基色→Rec.2020 基色（D65→D65）
        // 3. 在线性显示域应用调试亮度倍率，再除以 uHdrSdrRatio：把 SDR 白对齐到 HDR 域的
        //    brightness/ratio 位置（display-referred HDR，
        //    1.0 = HDR 峰值）。ratio = 5 时 SDR 白落在 0.2 处；ratio = 1 时直接打到 1.0
        //    （屏幕极亮 / 非 brightening 状态，HDR peak 已等于 SDR 白）。
        // 4. HLG OOTF⁻¹（display-referred → scene-referred，γ = 1.2，gray^(-1/6) 系数）
        // 5. HLG OETF 编码再预乘。
        // 这样 indicator 输出的物理亮度跟随显示器 SDR 白动态变化，屏幕越亮 ratio 越小，输出
        // HLG 信号越靠近 1.0，indicator 不再因为相对 HLG peak 比例固定而看起来偏暗。
        float safeRatio = max(uHdrSdrRatio, 1.0);
        float safeAlpha = max(r.a, 0.0001);
        vec3 straight = clamp(r.rgb / safeAlpha, 0.0, 1.0);
        vec3 linearSrgb = srgbToLinear(straight);
        vec3 linearBt2020 = linearSrgbToLinearBt2020(linearSrgb);
        vec3 hdrDisplayLinear = clamp(linearBt2020 * uIndicatorBrightnessScale / safeRatio, 0.0, 1.0);
        vec3 hlgEncoded = linearToHLG(hdrDisplayLinear);
        r = vec4(hlgEncoded * r.a, r.a);
    }

    vFragColor = r;
}