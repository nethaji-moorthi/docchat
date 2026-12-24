package com.docchat.document;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

/** Turns PDF pages into pictures, one at a time and with a fixed largest size, to fit a small server's memory. */
final class PageImages {

    static final String TYPE = "image/jpeg";
    /** Pixels on the longest side. Enough to read small print. */
    private static final int READING_SIZE = 2000;
    private static final int CHECKING_SIZE = 400;
    private static final int VISIBLE_DIFFERENCE = 10;

    private final PDDocument pdf;
    private final PDFRenderer renderer;

    PageImages(PDDocument pdf) {
        this.pdf = pdf;
        this.renderer = new PDFRenderer(pdf);
        renderer.setSubsamplingAllowed(true);
    }

    /** False for an empty page, which is not worth a call to the model. */
    boolean showsSomething(int pageNumber) throws IOException {
        BufferedImage image = draw(pageNumber, CHECKING_SIZE);
        int background = image.getRGB(0, 0);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (differs(background, image.getRGB(x, y))) {
                    return true;
                }
            }
        }
        return false;
    }

    byte[] jpeg(int pageNumber) throws IOException {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(draw(pageNumber, READING_SIZE), "jpg", bytes);
        return bytes.toByteArray();
    }

    private BufferedImage draw(int pageNumber, int longestSide) throws IOException {
        PDRectangle page = pdf.getPage(pageNumber - 1).getCropBox();
        float scale = longestSide / Math.max(1, Math.max(page.getWidth(), page.getHeight()));
        try {
            return renderer.renderImage(pageNumber - 1, scale, ImageType.RGB);
        } catch (OutOfMemoryError e) {
            // A small file can hold a picture that is enormous once opened.
            throw new DocumentException("Page %d holds a picture that is too large to read.".formatted(pageNumber));
        }
    }

    private static boolean differs(int first, int second) {
        for (int shift = 0; shift <= 16; shift += 8) {
            if (Math.abs((first >> shift & 0xFF) - (second >> shift & 0xFF)) > VISIBLE_DIFFERENCE) {
                return true;
            }
        }
        return false;
    }
}
