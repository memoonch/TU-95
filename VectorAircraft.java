import java.awt.geom.Area;
import java.awt.RenderingHints;
import java.util.HashMap;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import javax.imageio.ImageIO;
import javax.imageio.IIOImage;
import javax.imageio.ImageWriteParam;
import javax.imageio.stream.MemoryCacheImageOutputStream;

class VectorAircraft {
    private static final int SIDE_BITMAP_SCALE = 3;
    private static final int ROLL_BITMAP_SCALE = 3;
    private static final int[] PALETTE = {
        0x171b22, 0x292f39, 0x3f454e, 0x575e68, 0x6f7680, 0x858d97,
        0x9ca5af, 0xb4bdc7, 0xcdd4db, 0xe2e7ec, 0xf6f7f9, 0x912b31, 0xd24948
    };

    record Point(int x, int y) {}
    record Bounds(int left, int top, int right, int bottom) {
        int width() { return right - left; }
        int height() { return bottom - top; }
    }

    static Bounds visibleBounds(BufferedImage image) throws IOException {
        int left = image.getWidth(), top = image.getHeight(), right = 0, bottom = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (image.getRGB(x, y) >>> 24 < 70) continue;
                left = Math.min(left, x);
                top = Math.min(top, y);
                right = Math.max(right, x + 1);
                bottom = Math.max(bottom, y + 1);
            }
        }
        if (right <= left || bottom <= top) throw new IOException("Empty aircraft artwork");
        return new Bounds(left, top, right, bottom);
    }

    static class Bits {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int value;
        int used;

        void put(int number, int count) {
            for (int i = count - 1; i >= 0; i--) {
                value = (value << 1) | ((number >> i) & 1);
                if (++used == 8) {
                    bytes.write(value);
                    value = used = 0;
                }
            }
        }

        byte[] finish() {
            if (used != 0) bytes.write(value << (8 - used));
            return bytes.toByteArray();
        }
    }

    static int u16(byte[] bytes, int at) {
        return (bytes[at] & 255) | ((bytes[at + 1] & 255) << 8);
    }

    static int u32(byte[] bytes, int at) {
        return u16(bytes, at) | (u16(bytes, at + 2) << 16);
    }

    static void little(ByteArrayOutputStream stream, int number, int length) {
        for (int i = 0; i < length; i++) stream.write(number >> (8 * i));
    }

    static int rectLength(byte firstByte) {
        return (5 + 4 * ((firstByte & 255) >> 3) + 7) / 8;
    }

    static boolean aircraftShape(int id) {
        // Sprite 430 and the alternate flight pose sprites 627, 666, 761 and 782.
        return (id >= 285 && id <= 429 && id % 2 == 1)
            || id == 570 || (id >= 572 && id <= 626 && id % 2 == 0)
            || (id >= 629 && id <= 665 && id % 2 == 1)
            || (id >= 704 && id <= 760 && id % 2 == 0)
            || (id >= 763 && id <= 781 && id % 2 == 1);
    }

    static void contour(Bits bits, List<Point> points, int style) {
        Point origin = points.getFirst();
        bits.put(5, 6); // StyleChange with moveTo and fillStyle1.
        bits.put(16, 5);
        bits.put(origin.x, 16);
        bits.put(origin.y, 16);
        bits.put(style, 4);
        Point previous = origin;
        for (int i = 1; i <= points.size(); i++) {
            Point point = points.get(i % points.size());
            int dx = point.x - previous.x, dy = point.y - previous.y;
            if (dx == 0 && dy == 0) continue;
            int magnitude = Math.max(Math.abs(dx), Math.abs(dy));
            int width = Math.max(2, 33 - Integer.numberOfLeadingZeros(magnitude));
            bits.put(3, 2); // Straight edge.
            bits.put(width - 2, 4);
            bits.put(1, 1); // Both deltas.
            bits.put(dx, width);
            bits.put(dy, width);
            previous = point;
        }
    }

    static int signedBits(byte[] source, int start, int count) {
        int value = 0;
        for (int i = start; i < start + count; i++) {
            value = (value << 1) | ((source[i / 8] >> (7 - i % 8)) & 1);
        }
        return (value << (32 - count)) >> (32 - count);
    }

    static void setBits(byte[] destination, int start, int count, int value) {
        for (int i = 0; i < count; i++) {
            int position = start + i;
            int mask = 1 << (7 - position % 8);
            int bit = (value >>> (count - 1 - i)) & 1;
            destination[position / 8] = (byte)((destination[position / 8] & ~mask) | (bit * mask));
        }
    }

    static void scaleBitmapMatrix(byte[] shape, int matrixStart, int density) throws IOException {
        int start = matrixStart * 8;
        if (signedBits(shape, start, 1) == 0) throw new IOException("Missing side bitmap scale");
        int width = signedBits(shape, start + 1, 5) & 31;
        int x = start + 6, y = x + width;
        if (width != 22 || signedBits(shape, x, width) != 20 * 65536
                || signedBits(shape, y, width) != 20 * 65536) {
            throw new IOException("Unexpected source side bitmap scale");
        }
        int fixedScale = Math.round(20 * 65536f / density);
        setBits(shape, x, width, fixedScale);
        setBits(shape, y, width, fixedScale);
    }

    static Bounds shapeBounds(byte[] body) {
        int count = (body[2] & 255) >> 3;
        return new Bounds(signedBits(body, 21, count), signedBits(body, 21 + 2*count, count),
            signedBits(body, 21 + count, count), signedBits(body, 21 + 3*count, count));
    }

    static int paint(int pixel) {
        if ((pixel >>> 24) < 70) return -1;
        int red = (pixel >> 16) & 255, green = (pixel >> 8) & 255, blue = pixel & 255;
        if (red > green + 42 && red > blue + 34) return red > 170 ? 12 : 11;
        int luminance = (3 * red + 6 * green + blue) / 10;
        return Math.min(10, (luminance + 9) / 24);
    }

    static Area[] traceAircraft(BufferedImage source) {
        final int samples = 2, step = 20 / samples;
        var enlarged = new BufferedImage(source.getWidth() * samples, source.getHeight() * samples,
            BufferedImage.TYPE_INT_ARGB);
        var graphics = enlarged.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(source, 0, 0, enlarged.getWidth(), enlarged.getHeight(), null);
        } finally {
            graphics.dispose();
        }
        var paths = new Path2D.Double[PALETTE.length];
        Arrays.setAll(paths, ignored -> new Path2D.Double());
        for (int y = samples; y < enlarged.getHeight(); y++) {
            for (int start = 0; start < enlarged.getWidth();) {
                int color = paint(enlarged.getRGB(start, y)), end = start + 1;
                while (end < enlarged.getWidth() && paint(enlarged.getRGB(end, y)) == color) end++;
                if (color >= 0) {
                    int left = start * step - 1, right = end * step - 1;
                    int top = y * step - 21, bottom = top + step;
                    var path = paths[color];
                    path.moveTo(left, top);
                    path.lineTo(right, top);
                    path.lineTo(right, bottom);
                    path.lineTo(left, bottom);
                    path.closePath();
                }
                start = end;
            }
        }
        return Arrays.stream(paths).map(Area::new).toArray(Area[]::new);
    }

    record Slot(int width, int height, Bounds bounds) {}
    static BufferedImage fitBitmap(BufferedImage source, Bounds art, Slot slot, int scale) {
        var image = new BufferedImage(slot.width * scale, slot.height * scale, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            var target = slot.bounds;
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, target.left * scale, target.top * scale,
                target.right * scale, target.bottom * scale,
                art.left, art.top, art.right, art.bottom, null);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    static void tag(ByteArrayOutputStream output, int type, byte[] body) throws IOException {
        little(output, (type << 6) | 63, 2);
        little(output, body.length, 4);
        output.write(body);
    }

    static void bitmapTag(ByteArrayOutputStream output, int id, BufferedImage image) throws IOException {
        var body = new ByteArrayOutputStream();
        little(body, id, 2);
        body.write(5);
        little(body, image.getWidth(), 2);
        little(body, image.getHeight(), 2);
        try (var compressed = new DeflaterOutputStream(body)) {
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int argb = image.getRGB(x, y), alpha = argb >>> 24;
                    compressed.write(alpha);
                    for (int shift = 16; shift >= 0; shift -= 8) {
                        compressed.write((((argb >> shift) & 255) * alpha + 127) / 255);
                    }
                }
            }
        }
        tag(output, 36, body.toByteArray());
    }

    static int channel(int argb, int shift) {
        return (argb >>> shift) & 255;
    }

    record PaintedView(BufferedImage image, Bounds bounds) {
        static PaintedView read(BufferedImage image) throws IOException {
            return new PaintedView(image, visibleBounds(image));
        }

        int paint(double u, double v) {
            int x = Math.clamp((int)(u * bounds.width()), 0, bounds.width() - 1);
            int y = Math.clamp((int)(v * bounds.height()), 0, bounds.height() - 1);
            return image.getRGB(bounds.left + x, bounds.top + y);
        }
    }

    static PaintedView[] rollPaint(BufferedImage side, Path verticalPath, Path bankPath) throws IOException {
        var vertical = ImageIO.read(verticalPath.toFile());
        var bank = ImageIO.read(bankPath.toFile());
        if (vertical == null || bank == null) throw new IOException("Could not read HD roll artwork");
        var inverted = new BufferedImage(side.getWidth(), side.getHeight(), BufferedImage.TYPE_INT_ARGB);
        var graphics = inverted.createGraphics();
        try {
            graphics.drawImage(side, 0, side.getHeight(), side.getWidth(), -side.getHeight(), null);
        } finally {
            graphics.dispose();
        }
        int split = vertical.getHeight() / 2;
        int w = bank.getWidth() / 2, h = bank.getHeight() / 2;
        return new PaintedView[]{
            PaintedView.read(side),
            PaintedView.read(bank.getSubimage(0, 0, w, h)),
            PaintedView.read(vertical.getSubimage(0, 0, vertical.getWidth(), split)),
            PaintedView.read(bank.getSubimage(w, 0, w, h)),
            PaintedView.read(inverted),
            PaintedView.read(bank.getSubimage(0, h, w, h)),
            PaintedView.read(vertical.getSubimage(0, split, vertical.getWidth(), vertical.getHeight() - split)),
            PaintedView.read(bank.getSubimage(w, h, w, h))
        };
    }

    static int silver(double v, int shift) {
        int tone = (int)Math.round(113 + 94 * Math.sin(Math.PI * v) + 17 * (1 - 2 * v));
        return tone + (shift == 0 ? 6 : shift == 16 ? -4 : 0);
    }

    static BufferedImage rollFrame(BufferedImage original, Slot slot, PaintedView[] artwork, int index) {
        int density = ROLL_BITMAP_SCALE;
        int phase = index / 9;
        var first = artwork[phase % artwork.length];
        double blend = (index % 9) / 9.0;
        var next = artwork[(phase + 1) % artwork.length];
        if (index == 0 || index == 72) return fitBitmap(first.image, first.bounds, slot, density);

        // Render at the target size. The original contributes coverage only, never its color.
        var silhouette = fitBitmap(original, slot.bounds, slot, density);
        var result = new BufferedImage(silhouette.getWidth(), silhouette.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Bounds area = slot.bounds;
        int left = area.left * density, right = area.right * density;
        int top = area.top * density, bottom = area.bottom * density;
        for (int x = left; x < right; x++) {
            int columnTop = top, columnBottom = bottom;
            while (columnTop < columnBottom && channel(silhouette.getRGB(x, columnTop), 24) == 0) columnTop++;
            while (columnBottom > columnTop && channel(silhouette.getRGB(x, columnBottom - 1), 24) == 0) columnBottom--;
            double u = (x + .5 - left) / (right - left);
            for (int y = columnTop; y < columnBottom; y++) {
                int alpha = channel(silhouette.getRGB(x, y), 24);
                if (alpha == 0) continue;
                double v = (y + .5 - top) / (bottom - top);
                int a = first.paint(u, v), b = next.paint(u, v);
                double wa = channel(a, 24) * (1 - blend) / 255.0;
                double wb = channel(b, 24) * blend / 255.0;
                int pixel = alpha << 24;
                for (int shift = 0; shift <= 16; shift += 8) {
                    int color = (int)Math.round(channel(a, shift) * wa + channel(b, shift) * wb
                        + silver(v, shift) * (1 - wa - wb));
                    pixel |= color << shift;
                }
                result.setRGB(x, y, pixel);
            }
        }
        return result;
    }

    static void rollBitmapTag(ByteArrayOutputStream output, int id, BufferedImage image) throws IOException {
        jpegAlphaBitmapTag(output, id, image, .89f);
    }

    static void jpegAlphaBitmapTag(ByteArrayOutputStream output, int id, BufferedImage image, float quality)
            throws IOException {
        var rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        var opacity = new ByteArrayOutputStream();
        try (var compressed = new DeflaterOutputStream(opacity)) {
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int pixel = image.getRGB(x, y);
                    int alpha = channel(pixel, 24);
                    compressed.write(alpha);
                    rgb.setRGB(x, y, alpha == 0 ? 0x777777 : pixel);
                }
            }
        }
        var jpeg = new ByteArrayOutputStream();
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (var stream = new MemoryCacheImageOutputStream(jpeg)) {
            var options = writer.getDefaultWriteParam();
            options.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            options.setCompressionQuality(quality);
            writer.setOutput(stream);
            writer.write(null, new IIOImage(rgb, null, null), options);
        } finally {
            writer.dispose();
        }
        var body = new ByteArrayOutputStream();
        little(body, id, 2);
        little(body, jpeg.size(), 4);
        jpeg.writeTo(body);
        opacity.writeTo(body);
        tag(output, 35, body.toByteArray());
    }
    static byte[] vectorShape(byte[] body, Path images) throws IOException {
        int style = 2 + rectLength(body[2]);
        int id = u16(body, 0);
        Bounds bounds = shapeBounds(body);
        if (body[style] != 1 || ((body[style + 1] & 255) & 0xfc) != 0x40) {
            throw new IOException("Unexpected bitmap fill in shape " + id);
        }
        int imageId = u16(body, style + 2);
        var image = ImageIO.read(images.resolve(imageId + ".png").toFile());
        Area[] paths = traceAircraft(image);
        var out = new ByteArrayOutputStream();
        out.write(body, 0, style); // Keep the original shape ID and declared RECT.
        out.write(PALETTE.length + 1);
        out.write(new byte[5]); // A transparent vector fill retains the original bounds.
        for (int rgb : PALETTE) out.write(new byte[]{0, (byte)(rgb >> 16), (byte)(rgb >> 8), (byte)rgb, (byte)255});
        out.write(0); // No line styles.
        var bits = new Bits();
        bits.put(4, 4);
        bits.put(0, 4);
        contour(bits, List.of(new Point(bounds.left, bounds.top), new Point(bounds.right, bounds.top),
            new Point(bounds.right, bounds.bottom), new Point(bounds.left, bounds.bottom)), 1);
        for (int i = 0; i < paths.length; i++) {
            var points = new ArrayList<Point>();
            double[] coords = new double[6];
            for (var cursor = paths[i].getPathIterator(null, 2); !cursor.isDone(); cursor.next()) {
                switch (cursor.currentSegment(coords)) {
                    case PathIterator.SEG_MOVETO, PathIterator.SEG_LINETO ->
                        points.add(new Point((int)coords[0], (int)coords[1]));
                    case PathIterator.SEG_CLOSE -> {
                        if (points.size() >= 3) contour(bits, points, i + 2);
                        points.clear();
                    }
                    default -> throw new IOException("Unexpected curved contour");
                }
            }
        }
        bits.put(0, 6);
        out.write(bits.finish());
        return out.toByteArray();
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 8 || args[0].equals(args[2])) {
            throw new IllegalArgumentException("Usage: java VectorAircraft.java input.swf exported-images output.swf selected-art.png fitted-sprite.png vertical-views.png bank-views.png pose-directory");
        }
        var images = Path.of(args[1]);
        var art = ImageIO.read(Path.of(args[3]).toFile());
        if (art == null) throw new IOException("Could not read the selected aircraft image");
        Bounds artBounds = visibleBounds(art);
        var rollArtwork = rollPaint(art, Path.of(args[5]), Path.of(args[6]));
        Path poseDirectory = Files.createDirectories(Path.of(args[7]));
        var registeredSprites = new HashMap<Slot, Integer>();
        BufferedImage firstSprite = null;
        byte[] swf = Files.readAllBytes(Path.of(args[0]));
        if (swf[0] != 'C' || swf[1] != 'W' || swf[2] != 'S') throw new IOException("Expected CWS");
        byte[] movie;
        try (var compressed = new InflaterInputStream(new java.io.ByteArrayInputStream(swf, 8, swf.length - 8))) {
            movie = compressed.readAllBytes();
        }
        var changed = new ByteArrayOutputStream();
        int offset = rectLength(movie[0]) + 4;
        changed.write(movie, 0, offset);
        int count = 0;
        int fitted = 0;
        int rollFrames = 0;
        while (offset < movie.length) {
            int start = offset, header = u16(movie, offset), size = header & 63;
            offset += 2;
            if (size == 63) {
                size = u32(movie, offset);
                offset += 4;
            }
            int end = offset + size;
            int id = size >= 2 ? u16(movie, offset) : -1;
            if (header >> 6 == 2 && aircraftShape(id)) {
                byte[] shape = Arrays.copyOfRange(movie, offset, end);
                boolean roll = id <= 429;
                if (roll || (id >= 570 && id <= 665)) {
                    int fill = 2 + rectLength(shape[2]);
                    if (shape[fill] != 1 || ((shape[fill + 1] & 255) & 0xfc) != 0x40) {
                        throw new IOException("Unexpected bitmap fill in side shape " + id);
                    }
                    var original = ImageIO.read(images.resolve(u16(shape, fill + 2) + ".png").toFile());
                    var slot = new Slot(original.getWidth(), original.getHeight(), visibleBounds(original));
                    Integer bitmapId;
                    if (roll) {
                        bitmapId = 2100 + rollFrames++;
                        var pose = rollFrame(original, slot, rollArtwork, rollFrames - 1);
                        Path posePath = poseDirectory.resolve(String.format("pose-%02d.png", rollFrames));
                        ImageIO.write(pose, "png", posePath.toFile());
                        rollBitmapTag(changed, bitmapId, pose);
                    } else {
                        bitmapId = registeredSprites.get(slot);
                    }
                    if (bitmapId == null) {
                        bitmapId = 2000 + registeredSprites.size();
                        var sprite = fitBitmap(art, artBounds, slot, SIDE_BITMAP_SCALE);
                        bitmapTag(changed, bitmapId, sprite);
                        registeredSprites.put(slot, bitmapId);
                        if (id == 570) firstSprite = sprite;
                    }
                    shape[fill + 1] = (byte)(shape[fill + 1] & ~2); // Use the smoothed bitmap fill.
                    shape[fill + 2] = (byte)bitmapId.intValue();
                    shape[fill + 3] = (byte)(bitmapId >> 8);
                    scaleBitmapMatrix(shape, fill + 4, roll ? ROLL_BITMAP_SCALE : SIDE_BITMAP_SCALE);
                    tag(changed, 2, shape);
                    if (!roll) fitted++;
                } else {
                    tag(changed, 32, vectorShape(shape, images));
                }
                count++;
            } else {
                changed.write(movie, start, end - start);
            }
            offset = end;
        }
        if (count != 160 || fitted != 48 || rollFrames != 73) throw new IOException(
            "Unexpected aircraft artwork counts: " + count + ", " + fitted + ", " + rollFrames);
        var result = new ByteArrayOutputStream();
        result.write(swf, 0, 4);
        little(result, changed.size() + 8, 4);
        try (var deflate = new DeflaterOutputStream(result)) {
            changed.writeTo(deflate);
        }
        Files.write(Path.of(args[2]), result.toByteArray());
        if (firstSprite == null) throw new IOException("Missing default side sprite");
        ImageIO.write(firstSprite, "png", Path.of(args[4]).toFile());
        System.out.println("Imported " + fitted + " side poses and " + rollFrames
            + " stall-roll poses. Retained " + (count - fitted - rollFrames) + " vector alternate poses.");
    }
}
