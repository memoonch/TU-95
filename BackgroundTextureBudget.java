import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.zip.InflaterInputStream;

final class BackgroundTextureBudget {
    private static final int WIDTH_FACTOR = 2;
    private static final int HEIGHT_FACTOR = 4;
    private int bitmaps;
    private int shapes;

    boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag tag) throws IOException {
        if (tag.code() == 36 && (tag.id() == 78 || tag.id() == 86)) {
            VectorAircraft.bitmapTag(movie, tag.id(), reduce(tag.body()));
            bitmaps++;
            return true;
        }
        if (tag.code() == 32 && (tag.id() == 79 || tag.id() == 87)) {
            VectorAircraft.tag(movie, tag.code(), fit(tag.body(), tag.id() - 1));
            shapes++;
            return true;
        }
        return false;
    }

    private static BufferedImage reduce(byte[] definition) throws IOException {
        int width = VectorAircraft.u16(definition, 3);
        int height = VectorAircraft.u16(definition, 5);
        if (definition[2] != 5 || width % WIDTH_FACTOR != 0 || height % HEIGHT_FACTOR != 0) {
            throw new IOException("Unexpected background texture format");
        }
        var original = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE);
        int[] pixels = ((DataBufferInt)original.getRaster().getDataBuffer()).getData();
        try (var stream = new java.io.DataInputStream(new InflaterInputStream(
                new ByteArrayInputStream(definition, 7, definition.length - 7)))) {
            for (int i = 0; i < pixels.length; i++) pixels[i] = stream.readInt();
        }
        var small = new BufferedImage(width / WIDTH_FACTOR, height / HEIGHT_FACTOR,
            BufferedImage.TYPE_INT_ARGB);
        var graphics = small.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(original, 0, 0, small.getWidth(), small.getHeight(), null);
        } finally {
            graphics.dispose();
        }
        return small;
    }

    private static int matrixEnd(byte[] shape, int start) {
        int bit = start * 8;
        for (int pair = 0; pair < 2; pair++) {
            if (VectorAircraft.signedBits(shape, bit++, 1) != 0) {
                bit += 5 + 2 * (VectorAircraft.signedBits(shape, bit, 5) & 31);
            }
        }
        bit += 5 + 2 * (VectorAircraft.signedBits(shape, bit, 5) & 31);
        return (bit + 7) / 8;
    }

    private static byte[] fit(byte[] shape, int bitmap) throws IOException {
        int fill = 2 + VectorAircraft.rectLength(shape[2]);
        int second = matrixEnd(shape, fill + 4);
        int start = second + 3;
        int bit = start * 8;
        if (shape[fill] != 2 || shape[second] != 0x43
                || VectorAircraft.u16(shape, second + 1) != bitmap
                || VectorAircraft.signedBits(shape, bit, 1) == 0) {
            throw new IOException("Unexpected background bitmap fill");
        }
        int width = VectorAircraft.signedBits(shape, bit + 1, 5) & 31;
        int afterScale = bit + 6 + 2 * width;
        if (VectorAircraft.signedBits(shape, afterScale, 1) != 0) {
            throw new IOException("Background bitmap rotation needs separate scaling");
        }
        int end = matrixEnd(shape, start);
        var matrix = new VectorAircraft.Bits();
        matrix.put(1, 1);
        matrix.put(25, 5);
        matrix.put(WIDTH_FACTOR * VectorAircraft.signedBits(shape, bit + 6, width), 25);
        matrix.put(HEIGHT_FACTOR * VectorAircraft.signedBits(shape, bit + 6 + width, width), 25);
        for (int index = afterScale; index < end * 8; index++) {
            matrix.put(VectorAircraft.signedBits(shape, index, 1), 1);
        }
        var result = new ByteArrayOutputStream();
        result.write(shape, 0, start);
        result.write(matrix.finish());
        result.write(shape, end, shape.length - end);
        return result.toByteArray();
    }

    void verify() throws IOException {
        if (bitmaps != 2 || shapes != 2) throw new IOException("Missing background texture definitions");
    }
}
