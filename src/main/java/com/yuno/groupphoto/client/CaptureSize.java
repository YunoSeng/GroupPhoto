package com.yuno.groupphoto.client;

/** Dimensions of an image and the staging buffer used for reading it from GL. */
final class CaptureSize {
    static final int STRIP_PIXELS = 512 * 1024;
    final int width;
    final int height;

    private CaptureSize(int width, int height) {
        this.width = width;
        this.height = height;
    }

    static CaptureSize fit(int width, int height, double scale, int edge, long pixels) {
        if (width <= 0 || height <= 0 || edge <= 0 || pixels <= 0
                || !Double.isFinite(scale) || scale <= 0) throw new IllegalArgumentException("Invalid image bounds");
        double limit = Math.min(scale, (double) edge / Math.max(width, height));
        limit = Math.min(limit, Math.sqrt((double) pixels / ((long) width * height)));
        int w = Math.max(1, (int) Math.round(width * limit));
        int h = Math.max(1, (int) Math.round(height * limit));
        if ((long) w * h > pixels) {
            // Rounding may exceed the budget by a fraction of a row.
            if (w >= h) w = (int) (pixels / h);
            else h = (int) (pixels / w);
        }
        return new CaptureSize(w, h);
    }

    int stripRows() {
        return Math.min(height, Math.max(1, STRIP_PIXELS / width));
    }
}
