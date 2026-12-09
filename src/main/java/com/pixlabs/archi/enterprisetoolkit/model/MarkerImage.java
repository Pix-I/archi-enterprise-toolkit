package com.pixlabs.archi.enterprisetoolkit.model;

import java.io.ByteArrayOutputStream;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageLoader;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Display;

/**
 * Draws a marker symbol (e.g. ♥) as a small PNG with a transparent background, in the
 * marker's colour, for Archi to show as the element's image. The symbol is drawn white
 * on black, and that drawing's brightness becomes the PNG's transparency, so its edges
 * stay smooth on every platform.
 */
final class MarkerImage {

    /** Empty space kept around the symbol. */
    static final int MARGIN = 1;

    private MarkerImage() {
    }

    /** The PNG bytes. Call on the UI thread. */
    static byte[] png(Display display, String symbol, String colour, FontData fontData) {
        RGB rgb = rgb(colour);
        Font font = new Font(display, fontData);
        Image canvas = null;
        GC gc = null;
        try {
            // Measure, then draw white on black with room to spare
            gc = new GC(display);
            gc.setFont(font);
            Point size = gc.textExtent(symbol, SWT.DRAW_TRANSPARENT);
            gc.dispose();
            int width = size.x + 8, height = size.y + 8;
            canvas = new Image(display, width, height);
            gc = new GC(canvas);
            gc.setBackground(display.getSystemColor(SWT.COLOR_BLACK));
            gc.fillRectangle(0, 0, width, height);
            gc.setForeground(display.getSystemColor(SWT.COLOR_WHITE));
            gc.setAntialias(SWT.ON);
            gc.setTextAntialias(SWT.ON);
            gc.setFont(font);
            gc.drawText(symbol, 4, 4, true);
            gc.dispose();
            gc = null;
            return png(canvas.getImageData(), rgb);
        }
        finally {
            if(gc != null) {
                gc.dispose();
            }
            if(canvas != null) {
                canvas.dispose();
            }
            font.dispose();
        }
    }

    /** The marker in its colour, cut to the drawn symbol, from a white-on-black drawing. */
    static byte[] png(ImageData drawing, RGB colour) {
        int[][] alpha = new int[drawing.width][drawing.height];
        int left = drawing.width, top = drawing.height, right = -1, bottom = -1;
        for(int x = 0; x < drawing.width; x++) {
            for(int y = 0; y < drawing.height; y++) {
                RGB pixel = drawing.palette.getRGB(drawing.getPixel(x, y));
                int a = Math.max(pixel.red, Math.max(pixel.green, pixel.blue));
                alpha[x][y] = a;
                if(a > 0) {
                    left = Math.min(left, x);
                    top = Math.min(top, y);
                    right = Math.max(right, x);
                    bottom = Math.max(bottom, y);
                }
            }
        }
        if(right < 0) {
            throw new IllegalArgumentException("the marker symbol draws nothing");
        }
        int width = right - left + 1 + 2 * MARGIN, height = bottom - top + 1 + 2 * MARGIN;
        ImageData image = new ImageData(width, height, 24, new PaletteData(0xFF0000, 0x00FF00, 0x0000FF));
        int pixel = image.palette.getPixel(colour);
        for(int x = 0; x < width; x++) {
            for(int y = 0; y < height; y++) {
                int sx = left + x - MARGIN, sy = top + y - MARGIN;
                boolean inside = sx >= left && sx <= right && sy >= top && sy <= bottom;
                image.setPixel(x, y, pixel);
                image.setAlpha(x, y, inside ? alpha[sx][sy] : 0);
            }
        }
        ImageLoader loader = new ImageLoader();
        loader.data = new ImageData[] { image };
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        loader.save(out, SWT.IMAGE_PNG);
        return out.toByteArray();
    }

    /** #E0245E -> RGB; anything else is black. */
    static RGB rgb(String colour) {
        if(colour != null && colour.matches("#[0-9A-Fa-f]{6}")) {
            int value = Integer.parseInt(colour.substring(1), 16);
            return new RGB((value >> 16) & 0xFF, (value >> 8) & 0xFF, value & 0xFF);
        }
        return new RGB(0, 0, 0);
    }
}
