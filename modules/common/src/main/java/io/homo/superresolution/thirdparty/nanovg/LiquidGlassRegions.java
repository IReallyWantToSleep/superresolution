package io.homo.superresolution.thirdparty.nanovg;

import java.nio.ByteBuffer;

final class LiquidGlassRegions {
    record Rect(int x0, int y0, int x1, int y1) {
        int width() { return x1 - x0; }
        int height() { return y1 - y0; }

        Rect expand(int x, int y, int width, int height) {
            return new Rect(Math.max(0, x0 - x), Math.max(0, y0 - y),
                    Math.min(width, x1 + x), Math.min(height, y1 + y));
        }
    }

    final Rect copy;
    final Rect reduced;
    final Rect horizontal;
    final Rect output;
    final int scale;
    final boolean gaussian;

    private LiquidGlassRegions(Rect copy, Rect reduced, Rect horizontal, Rect output,
                               int scale, boolean gaussian) {
        this.copy = copy;
        this.reduced = reduced;
        this.horizontal = horizontal;
        this.output = output;
        this.scale = scale;
        this.gaussian = gaussian;
    }

    static LiquidGlassRegions create(ByteBuffer vertices, int vertexOffset,
                                     ByteBuffer uniforms, int offset, int width, int height) {
        double shapeWidth = uniforms.getFloat(offset + 24);
        double shapeHeight = uniforms.getFloat(offset + 28);
        double axisXx = uniforms.getFloat(offset + 112);
        double axisXy = uniforms.getFloat(offset + 116);
        double axisYx = uniforms.getFloat(offset + 120);
        double axisYy = uniforms.getFloat(offset + 124);
        double localX = vertices.getFloat(vertexOffset + 8);
        double localY = vertices.getFloat(vertexOffset + 12);
        double originX = vertices.getFloat(vertexOffset) - axisXx * localX - axisYx * localY;
        double originY = vertices.getFloat(vertexOffset + 4) - axisXy * localX - axisYy * localY;
        double centerX = originX + axisXx * shapeWidth * 0.5 + axisYx * shapeHeight * 0.5;
        double centerY = originY + axisXy * shapeWidth * 0.5 + axisYy * shapeHeight * 0.5;

        double cornerRadius = Math.max(0.5, Math.min(Math.min(uniforms.getFloat(offset + 32),
                uniforms.getFloat(offset + 36)), Math.min(uniforms.getFloat(offset + 40),
                uniforms.getFloat(offset + 44))));
        double cornerExtent = cornerRadius * (1.0 - 1.0 / Math.sqrt(2.0))
                / (1.0 - Math.pow(2.0, -1.0 / 2.5));
        double refractionWidth = Math.min(uniforms.getFloat(offset + 108),
                Math.min(cornerExtent, Math.max(Math.min(shapeWidth, shapeHeight) * 0.5, 0.5)));
        double shift = maxShift(uniforms.getFloat(offset + 64), uniforms.getFloat(offset + 80),
                refractionWidth, uniforms.getFloat(offset + 84), uniforms.getFloat(offset + 88));
        double extentX = Math.abs(axisXx) * (shapeWidth * 0.5 + 1.3)
                + Math.abs(axisYx) * (shapeHeight * 0.5 + 1.3)
                + Math.hypot(axisXx, axisYx) * shift + 1.0;
        double extentY = Math.abs(axisXy) * (shapeWidth * 0.5 + 1.3)
                + Math.abs(axisYy) * (shapeHeight * 0.5 + 1.3)
                + Math.hypot(axisXy, axisYy) * shift + 1.0;
        return forSamplingBounds(centerX - extentX, centerY - extentY,
                centerX + extentX, centerY + extentY, uniforms.getFloat(offset + 92), width, height);
    }

    static double maxShift(double ior, double thickness, double refractionWidth,
                           double displacement, double spread) {
        double eta = 1.0 / Math.max(ior, 1.0001);
        double slope = 11.430052;
        double root = Math.sqrt(1.0 + (1.0 - eta * eta) * slope * slope);
        double tangent = slope * (root - eta) / (eta * slope * slope + root);
        return tangent * (thickness + refractionWidth * 0.5) * displacement * (1.0 + spread);
    }

    static LiquidGlassRegions forSamplingBounds(double minX, double minY, double maxX, double maxY,
                                                float sigma, int width, int height) {
        int scale = sigma < 0.3 ? 1 : Math.max(2, Math.min(24, (int) Math.ceil(sigma / 4.0)));
        float reducedSigma = sigma / scale;
        boolean gaussian = scale > 1 && reducedSigma >= 0.3;
        int logicalWidth = (width + scale - 1) / scale;
        int logicalHeight = (height + scale - 1) / scale;
        Rect output = new Rect(firstTexel(minX / scale, logicalWidth), firstTexel(minY / scale, logicalHeight),
                lastTexel(maxX / scale, logicalWidth), lastTexel(maxY / scale, logicalHeight));
        int span = gaussian ? Math.min((int) Math.ceil(reducedSigma * 3.0f), 12) : 0;
        Rect horizontal = output.expand(0, span, logicalWidth, logicalHeight);
        Rect reduced = horizontal.expand(span, 0, logicalWidth, logicalHeight);
        if (scale == 1) {
            return new LiquidGlassRegions(output, reduced, horizontal, output, scale, false);
        }
        int footprint = 2 * Math.min(10, (scale + 1) / 2);
        Rect copy = new Rect(Math.min(width - 1, reduced.x0 * scale),
                Math.min(height - 1, reduced.y0 * scale),
                Math.min(width, (reduced.x1 - 1) * scale + footprint),
                Math.min(height, (reduced.y1 - 1) * scale + footprint));
        return new LiquidGlassRegions(copy, reduced, horizontal, output, scale, gaussian);
    }

    private static int firstTexel(double coordinate, int size) {
        return (int) Math.max(0, Math.min(size - 1, Math.floor(coordinate - 0.5)));
    }

    private static int lastTexel(double coordinate, int size) {
        return (int) Math.max(1, Math.min(size, Math.floor(coordinate - 0.5) + 2));
    }

    Rect outputForPass(int pass) {
        return pass == 0 ? reduced : pass == 1 ? horizontal : output;
    }

    Rect sourceForPass(int pass) {
        return pass == 0 ? copy : pass == 1 ? reduced : horizontal;
    }
}
