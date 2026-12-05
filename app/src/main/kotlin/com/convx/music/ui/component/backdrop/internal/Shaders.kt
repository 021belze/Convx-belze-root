/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 */

package com.convx.music.ui.component.backdrop.internal

import org.intellij.lang.annotations.Language

@Language("AGSL")
private const val RoundedRectSDF = """
float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        float2 m = max(cornerCoord, 0.0);
        float mLen = length(m);
        float2 norm = mLen > 0.001 ? (m / mLen) : float2(0.0, 0.0);
        return sign(coord) * norm;
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}"""

@Language("AGSL")
internal const val RoundedRectRefractionShaderString = """
uniform shader content;

uniform float2 halfSize;
uniform float minHalf;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform int circleMapMode;

$RoundedRectSDF

float circleMap(float x) {
    if (circleMapMode == 1) {
        return x * x;
    }
    return 1.0 - sqrt(max(0.0, 1.0 - x * x));
}

half4 main(float2 coord) {
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float maxSafeHeight = max(minHalf * 0.45, 1.0);
    float safeRefractionHeight = min(refractionHeight, maxSafeHeight);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= safeRefractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);

    float ratio = clamp(-sd / safeRefractionHeight, 0.0, 1.0);
    float d = circleMap(1.0 - ratio) * refractionAmount;
    float gradRadius = min(radius * 1.5, minHalf);
    float2 gradBase = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    float2 grad;
    if (depthEffect > 0.5) {
        float centerDist = length(centeredCoord);
        float2 safeCenterDir = centerDist > 0.001 ? (centeredCoord / centerDist) : float2(0.0, 0.0);
        float2 gradCombined = gradBase + safeCenterDir;
        float gradLen = length(gradCombined);
        grad = gradLen > 0.001 ? (gradCombined / gradLen) : float2(0.0, 0.0);
    } else {
        grad = gradBase;
    }
    float2 refractedCoord = coord + d * grad;
    return content.eval(refractedCoord);
}"""

/** Upper bound of glass surfaces [MultiRefractionShaderString] refracts in one pass. */
internal const val MultiRefractionMaxShapes = 8

/**
 * [RoundedRectRefractionShaderString] for up to [MultiRefractionMaxShapes] rounded rects in ONE
 * pass over the shared glass pool, so each bar surface no longer needs its own offscreen layer
 * plus its own lens pass.
 */
@Language("AGSL")
internal val MultiRefractionShaderString = """
uniform shader content;

uniform float4 rects[$MultiRefractionMaxShapes];
uniform float4 radii[$MultiRefractionMaxShapes];
uniform float4 lens[$MultiRefractionMaxShapes];
uniform int count;

$RoundedRectSDF

float circleMap(float x) {
    return 1.0 - sqrt(max(0.0, 1.0 - x * x));
}

half4 main(float2 coord) {
    for (int i = 0; i < $MultiRefractionMaxShapes; i++) {
        if (i >= count) break;
        float4 r = rects[i];
        if (coord.x >= r.x && coord.y >= r.y && coord.x <= r.z && coord.y <= r.w) {
            float2 halfSize = (r.zw - r.xy) * 0.5;
            float minHalf = min(halfSize.x, halfSize.y);
            float2 centeredCoord = coord - (r.xy + halfSize);
            float radius = radiusAt(centeredCoord, radii[i]);
            float maxSafeHeight = max(minHalf * 0.45, 1.0);
            float safeRefractionHeight = min(lens[i].x, maxSafeHeight);
            float sd = sdRoundedRect(centeredCoord, halfSize, radius);
            if (sd > 0.0) continue;
            if (-sd >= safeRefractionHeight) {
                return content.eval(coord);
            }
            sd = min(sd, 0.0);
            float ratio = clamp(-sd / safeRefractionHeight, 0.0, 1.0);
            float d = circleMap(1.0 - ratio) * lens[i].y;
            float gradRadius = min(radius * 1.5, minHalf);
            float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
            if (lens[i].z > 0.5) {
                float centerDist = length(centeredCoord);
                float2 safeCenterDir = centerDist > 0.001 ? (centeredCoord / centerDist) : float2(0.0, 0.0);
                float2 gradCombined = grad + safeCenterDir;
                float gradLen = length(gradCombined);
                grad = gradLen > 0.001 ? (gradCombined / gradLen) : float2(0.0, 0.0);
            }
            return content.eval(coord + d * grad);
        }
    }
    return content.eval(coord);
}"""

@Language("AGSL")
internal const val RoundedRectRefractionWithDispersionShaderString = """
uniform shader content;

uniform float2 halfSize;
uniform float minHalf;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float chromaticAberration;
uniform int circleMapMode;

$RoundedRectSDF

float circleMap(float x) {
    if (circleMapMode == 1) {
        return x * x;
    }
    return 1.0 - sqrt(max(0.0, 1.0 - x * x));
}

half4 main(float2 coord) {
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float maxSafeHeight = max(minHalf * 0.45, 1.0);
    float safeRefractionHeight = min(refractionHeight, maxSafeHeight);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= safeRefractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);

    float ratio = clamp(-sd / safeRefractionHeight, 0.0, 1.0);
    float d = circleMap(1.0 - ratio) * refractionAmount;
    float gradRadius = min(radius * 1.5, minHalf);
    float2 gradBase = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    float2 grad;
    if (depthEffect > 0.5) {
        float centerDist = length(centeredCoord);
        float2 safeCenterDir = centerDist > 0.001 ? (centeredCoord / centerDist) : float2(0.0, 0.0);
        float2 gradCombined = gradBase + safeCenterDir;
        float gradLen = length(gradCombined);
        grad = gradLen > 0.001 ? (gradCombined / gradLen) : float2(0.0, 0.0);
    } else {
        grad = gradBase;
    }
    float2 refractedCoord = coord + d * grad;
    float denom = max(halfSize.x * halfSize.y, 1.0);
    float dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / denom);
    float2 dispersedCoord = d * grad * dispersionIntensity;

    half4 refr = content.eval(refractedCoord);
    half4 refrRed = content.eval(refractedCoord + dispersedCoord);
    half4 refrBlue = content.eval(refractedCoord - dispersedCoord);
    return half4(refrRed.r, refr.g, refrBlue.b, refr.a);
}"""

@Language("AGSL")
internal const val DefaultHighlightShaderString = """
uniform float2 halfSize;
uniform float minHalf;
uniform float4 cornerRadii;
layout(color) uniform half4 color;
uniform float2 lightDir;
uniform float falloff;

$RoundedRectSDF

half4 main(float2 coord) {
    float2 centeredCoord = coord - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float gradRadius = min(radius * 1.5, minHalf);
    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    float d = dot(grad, lightDir);
    float intensity = pow(abs(d), falloff);
    return color * intensity;
}"""

@Language("AGSL")
internal const val AmbientHighlightShaderString = """
uniform float2 halfSize;
uniform float minHalf;
uniform float4 cornerRadii;
uniform float2 lightDir;
uniform float falloff;

$RoundedRectSDF

half4 main(float2 coord) {
    float2 centeredCoord = coord - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float gradRadius = min(radius * 1.5, minHalf);
    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    float d = dot(grad, lightDir);
    float intensity = pow(abs(d), falloff);
    float t = step(0.0, d);
    return half4(t, t, t, 1.0) * intensity;
}"""
