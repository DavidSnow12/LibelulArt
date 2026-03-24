package com.squareup.gifencoder;

import java.io.IOException;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

public final class TransparentGifEncoder {
    private static final int GIF_TRAILER = 0x3B;

    private final OutputStream outputStream;
    private final int screenWidth;
    private final int screenHeight;

    public TransparentGifEncoder(OutputStream outputStream, int screenWidth, int screenHeight, int loopCount)
            throws IOException {
        this.outputStream = outputStream;
        this.screenWidth = screenWidth;
        this.screenHeight = screenHeight;

        HeaderBlock.write(outputStream);
        LogicalScreenDescriptorBlock.write(outputStream, screenWidth, screenHeight, false, 1, false, 0, 0, 0);
        NetscapeLoopingExtensionBlock.write(outputStream, loopCount);
    }

    public synchronized void addImage(int[] argb, int width, ImageOptions options) throws IOException {
        if (width <= 0 || argb.length == 0 || argb.length % width != 0) {
            throw new IllegalArgumentException("Frame dimensions are invalid.");
        }

        int height = argb.length / width;
        if (options.left + width > screenWidth || options.top + height > screenHeight) {
            throw new IllegalArgumentException("Image does not fit in screen.");
        }

        EncodedImage encodedImage = prepareEncodedImage(argb, width, options);
        GraphicsControlExtensionBlock.write(
                outputStream,
                options.disposalMethod,
                false,
                encodedImage.hasTransparency,
                options.delayCentiseconds,
                encodedImage.transparentColorIndex
        );
        ImageDescriptorBlock.write(
                outputStream,
                options.left,
                options.top,
                width,
                height,
                true,
                false,
                false,
                getColorTableSizeField(encodedImage.colorTableSize)
        );
        encodedImage.colorTable.write(outputStream);

        LzwEncoder lzwEncoder = new LzwEncoder(encodedImage.colorTableSize);
        byte[] imageData = lzwEncoder.encode(encodedImage.indices);
        ImageDataBlock.write(outputStream, lzwEncoder.getMinimumCodeSize(), imageData);
    }

    public synchronized void finishEncoding() throws IOException {
        outputStream.write(GIF_TRAILER);
    }

    private EncodedImage prepareEncodedImage(int[] argb, int width, ImageOptions options) {
        boolean hasTransparentPixels = false;
        for (int color : argb) {
            if (((color >>> 24) & 0xFF) == 0) {
                hasTransparentPixels = true;
                break;
            }
        }

        if (!hasTransparentPixels) {
            return prepareOpaqueImage(Image.fromRgb(stripAlpha(argb), width), options);
        }

        return prepareTransparentImage(argb, width, options);
    }

    private EncodedImage prepareOpaqueImage(Image image, ImageOptions options) {
        Multiset<Color> colors = image.getColors();
        Set<Color> palette = new LinkedHashSet<>(colors.getDistinctElements());
        if (palette.size() > 256) {
            palette = new LinkedHashSet<>(options.quantizer.quantize(colors, 256));
            image = options.ditherer.dither(image, palette);
        }

        ColorTable colorTable = ColorTable.fromColors(palette);
        return new EncodedImage(
                colorTable,
                colorTable.paddedSize(),
                colorTable.getIndices(image),
                false,
                0
        );
    }

    private EncodedImage prepareTransparentImage(int[] argb, int width, ImageOptions options) {
        int height = argb.length / width;
        boolean[] transparentMask = new boolean[argb.length];
        HashMultiset<Color> opaqueColors = new HashMultiset<>();
        Set<Integer> usedOpaqueRgb = new HashSet<>();

        for (int index = 0; index < argb.length; index++) {
            int color = argb[index];
            if (((color >>> 24) & 0xFF) == 0) {
                transparentMask[index] = true;
                continue;
            }

            int rgb = color & 0x00FFFFFF;
            usedOpaqueRgb.add(rgb);
            opaqueColors.add(Color.fromRgbInt(rgb));
        }

        int transparentRgb = findUnusedRgb(usedOpaqueRgb);
        Color transparentColor = Color.fromRgbInt(transparentRgb);

        Set<Color> opaquePalette = new LinkedHashSet<>(opaqueColors.getDistinctElements());
        if (opaquePalette.size() > 255) {
            opaquePalette = new LinkedHashSet<>(options.quantizer.quantize(opaqueColors, 255));
        }

        Color[][] pixels = new Color[height][width];
        int transparentPixelIndex = -1;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixelIndex = y * width + x;
                if (transparentMask[pixelIndex]) {
                    pixels[y][x] = transparentColor;
                    if (transparentPixelIndex < 0) {
                        transparentPixelIndex = pixelIndex;
                    }
                    continue;
                }

                Color sourceColor = Color.fromRgbInt(argb[pixelIndex] & 0x00FFFFFF);
                pixels[y][x] = opaquePalette.isEmpty()
                        ? sourceColor
                        : sourceColor.getNearestColor(opaquePalette);
            }
        }

        Set<Color> palette = new LinkedHashSet<>(opaquePalette);
        palette.add(transparentColor);

        Image image = Image.fromColors(pixels);
        ColorTable colorTable = ColorTable.fromColors(palette);
        int[] indices = colorTable.getIndices(image);
        int transparentColorIndex = transparentPixelIndex >= 0 ? indices[transparentPixelIndex] : 0;

        return new EncodedImage(
                colorTable,
                colorTable.paddedSize(),
                indices,
                true,
                transparentColorIndex
        );
    }

    private int[] stripAlpha(int[] argb) {
        int[] rgb = new int[argb.length];
        for (int index = 0; index < argb.length; index++) {
            rgb[index] = argb[index] & 0x00FFFFFF;
        }
        return rgb;
    }

    private int findUnusedRgb(Set<Integer> usedOpaqueRgb) {
        int[] candidates = {
                0x00FF00FF,
                0x0000FF00,
                0x00FFFF00,
                0x0000FFFF,
                0x00FF0000,
                0x00000000,
                0x00FFFFFF
        };
        for (int candidate : candidates) {
            int rgb = candidate & 0x00FFFFFF;
            if (!usedOpaqueRgb.contains(rgb)) {
                return rgb;
            }
        }

        for (int rgb = 0; rgb <= 0x00FFFFFF; rgb++) {
            if (!usedOpaqueRgb.contains(rgb)) {
                return rgb;
            }
        }

        throw new IllegalStateException("Could not reserve a transparent color.");
    }

    private int getColorTableSizeField(int paddedSize) {
        int fieldValue = 0;
        while ((1 << (fieldValue + 1)) < paddedSize) {
            fieldValue++;
        }
        return fieldValue;
    }

    private static final class EncodedImage {
        final ColorTable colorTable;
        final int colorTableSize;
        final int[] indices;
        final boolean hasTransparency;
        final int transparentColorIndex;

        EncodedImage(
                ColorTable colorTable,
                int colorTableSize,
                int[] indices,
                boolean hasTransparency,
                int transparentColorIndex
        ) {
            this.colorTable = colorTable;
            this.colorTableSize = colorTableSize;
            this.indices = indices;
            this.hasTransparency = hasTransparency;
            this.transparentColorIndex = transparentColorIndex;
        }
    }
}
