package com.yuno.groupphoto.client;

import com.yuno.groupphoto.GroupPhotoConfig;

/** Compute a zoom factor without saving transient values in the player's options. */
final class Zoom {
    private boolean held;
    private int steps;
    private float target = 1F;
    private float factor = 1F;
    private long lastFrame;
    private float multiplier = 1F;
    private float previousMultiplier = 1F;

    void trackFov(float value) {
        // EntityRenderer interpolates these two tick values after applying the options FOV.
        previousMultiplier = multiplier;
        if (!Float.isFinite(value)) value = 1F;
        multiplier = Math.min(1.5F, Math.max(0.1F, (value + multiplier) * 0.5F));
    }

    void clearFov() {
        multiplier = previousMultiplier = 1F;
    }

    void scroll(int delta) {
        if (delta == 0) return;
        // LWJGL normally reports 120 units per notch. High-resolution wheels may report less.
        int ticks = delta / 120;
        steps = Math.max(-512, Math.min(512, steps + (ticks != 0 ? ticks : Integer.signum(delta))));
    }

    float update(boolean down, float baseFov, long now) {
        if (!down && !held && factor == 1F) {
            steps = 0;
            return baseFov;
        }
        float ceiling = 170F / Math.max(1F, Math.max(previousMultiplier, multiplier));
        if (down && !held) target = GroupPhotoConfig.zoomDefault;
        held = down;
        if (down) {
            if (steps != 0) target *= Math.pow(GroupPhotoConfig.zoomWheelStep, -steps);
            // A projection at or beyond 180 degrees reverses the image.
            float max = Math.min(GroupPhotoConfig.zoomMax, ceiling / baseFov);
            target = Math.min(max, Math.max(GroupPhotoConfig.zoomMin, target));
        } else {
            target = 1F;
        }
        steps = 0;

        if (factor != target) {
            double frames = lastFrame == 0 ? 1 : Math.min(6, Math.max(0, now - lastFrame) * 6e-8);
            double blend = 1D - Math.pow(1D - GroupPhotoConfig.zoomSmoothSpeed, frames);
            factor += (target - factor) * blend;
            if (Math.abs(factor - target) * baseFov < 0.05F) factor = target;
        }
        lastFrame = (held || factor != 1F) ? now : 0;
        return Math.min(ceiling, baseFov * factor);
    }

    float sensitivity(float base) {
        if (!held || !GroupPhotoConfig.zoomAdjustSensitivity) return base;
        return Math.min(1F, base * Math.max(target, 0.02F));
    }

    void reset() {
        held = false;
        steps = 0;
        factor = target = 1F;
        lastFrame = 0;
    }
}
