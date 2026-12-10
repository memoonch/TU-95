import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.DeflaterOutputStream;
import javax.imageio.ImageIO;

class ReviewGeneratedRoll {
    private static final int FIRST_SHAPE_ID = 100;
    private static final int GRID = 4;
    private static final int POSES = GRID * GRID;
    private static final int FRAMES = 74;
    private static final int DISPLAY_WIDTH = 137;
    private static final int AXIS_Y = 104;
    private static final int DORSAL_POSE = 4;
    private static final int DORSAL_EXTRA_FRAMES = 3;

    static int hold(int pose) {
        int base = FRAMES - DORSAL_EXTRA_FRAMES;
        return (pose + 1) * base / POSES - pose * base / POSES
            + (pose == DORSAL_POSE ? DORSAL_EXTRA_FRAMES : 0);
    }

    static double fuselageAxis(java.awt.image.BufferedImage sprite) {
        double total = 0;
        int columns = 0;
        // Measure the fuselage behind the nose, beyond the wings and engines.
        for (int x = sprite.getWidth() * 86 / 100; x < sprite.getWidth() * 93 / 100; x++) {
            int top = sprite.getHeight(), bottom = -1;
            for (int y = 0; y < sprite.getHeight(); y++) {
                if (sprite.getRGB(x, y) >>> 24 < 150) continue;
                top = Math.min(top, y);
                bottom = y;
            }
            if (bottom >= top) {
                total += (top + bottom + 1) / 2.0;
                columns++;
            }
        }
        return columns == 0 ? sprite.getHeight() / 2.0 : total / columns;
    }
    static byte[] rect(int left, int top, int right, int bottom) {
        var bits = new VectorAircraft.Bits();
        bits.put(14, 5);
        for (int n : new int[]{left, right, top, bottom}) bits.put(n, 14);
        return bits.finish();
    }

    static byte[] shape(int id, int bitmapId, int width,
                        VectorAircraft.Bounds destination) throws IOException {
        int left = destination.left() * 20, top = destination.top() * 20;
        int right = left + destination.width() * 20, bottom = top + destination.height() * 20;
        var matrix = new VectorAircraft.Bits();
        matrix.put(1, 1);
        matrix.put(22, 5);
        int scale = Math.round((right - left) * 65536f / width);
        matrix.put(scale, 22);
        matrix.put(scale, 22);
        matrix.put(0, 1);
        matrix.put(14, 5);
        matrix.put(left, 14);
        matrix.put(top, 14);

        var out = new ByteArrayOutputStream();
        VectorAircraft.little(out, id, 2);
        out.write(rect(left, top, right, bottom));
        out.write(1);
        out.write(0x41); // Clipped bitmap with smoothing.
        VectorAircraft.little(out, bitmapId, 2);
        out.write(matrix.finish());
        out.write(0);
        var edges = new VectorAircraft.Bits();
        edges.put(4, 4);
        edges.put(0, 4);
        VectorAircraft.contour(edges, List.of(new VectorAircraft.Point(left, top),
            new VectorAircraft.Point(right, top), new VectorAircraft.Point(right, bottom),
            new VectorAircraft.Point(left, bottom)), 1);
        edges.put(0, 6);
        out.write(edges.finish());
        return out.toByteArray();
    }

    private static final int RASTER_SCALE = 3;
    private static final int SPRITE_HEIGHT = 126;

    private static java.awt.image.BufferedImage crop(java.awt.image.BufferedImage image) throws IOException {
        var bounds = VectorAircraft.visibleBounds(image);
        return image.getSubimage(bounds.left(), bounds.top(), bounds.width(), bounds.height());
    }

    private static void project(java.awt.Graphics2D graphics, java.awt.image.BufferedImage image,
                                double verticalScale, double centerline) {
        double scale = DISPLAY_WIDTH * RASTER_SCALE / (double)image.getWidth();
        var transform = new java.awt.geom.AffineTransform();
        transform.translate(0, SPRITE_HEIGHT * RASTER_SCALE / 2.0);
        transform.scale(scale, scale * verticalScale);
        transform.translate(0, -centerline);

        graphics.drawImage(image, transform, null);
    }

    private static java.util.List<java.awt.image.BufferedImage> originalPoses(Path source) throws IOException {
        byte[] movie = InstallAirportImage.decompress(Files.readAllBytes(source));
        var bitmaps = new java.util.HashMap<Integer, java.awt.image.BufferedImage>();
        var fills = new java.util.HashMap<Integer, Integer>();
        var frames = new java.util.ArrayList<java.awt.image.BufferedImage>();
        int shape = 0;
        for (var tag : InstallAirportImage.readTags(movie, VectorAircraft.rectLength(movie[0]) + 4)) {
            byte[] body = tag.body();
            if (tag.code() == 35) {
                int jpeg = VectorAircraft.u32(body, 2);
                var rgb = ImageIO.read(new java.io.ByteArrayInputStream(body, 6, jpeg));
                var alpha = new java.util.zip.InflaterInputStream(
                    new java.io.ByteArrayInputStream(body, 6 + jpeg, body.length - 6 - jpeg)).readAllBytes();
                var image = new java.awt.image.BufferedImage(rgb.getWidth(), rgb.getHeight(),
                    java.awt.image.BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < image.getHeight(); y++) {
                    for (int x = 0; x < image.getWidth(); x++) {
                        int opacity = alpha[y * image.getWidth() + x] & 255;
                        image.setRGB(x, y, opacity << 24 | rgb.getRGB(x, y) & 0xffffff);
                    }
                }
                bitmaps.put(tag.id(), crop(image));
            } else if (tag.code() == 2) {
                int fill = 2 + VectorAircraft.rectLength(body[2]);
                fills.put(tag.id(), VectorAircraft.u16(body, fill + 2));
            } else if (tag.code() == 26 && (body[0] & 2) != 0) {
                shape = VectorAircraft.u16(body, 3);
            } else if (tag.code() == 1) {
                var image = bitmaps.get(fills.get(shape));
                if (image == null) throw new IOException("Missing original roll bitmap");
                frames.add(image);
            }
        }
        if (frames.size() != FRAMES) throw new IOException("Unexpected original roll frame count");
        return frames;
    }

    private static int[] columnBounds(java.awt.image.BufferedImage image, int x) {
        int top = 0, end = image.getHeight();
        while (top < end && image.getRGB(x, top) >>> 24 < 40) top++;
        while (end > top && image.getRGB(x, end - 1) >>> 24 < 40) end--;
        return new int[]{top, end};
    }

    private static java.awt.image.BufferedImage applySilhouette(java.awt.image.BufferedImage paint,
            java.awt.image.BufferedImage pose, double centerline) {
        var mask = new java.awt.image.BufferedImage(paint.getWidth(), paint.getHeight(),
            java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var graphics = mask.createGraphics();
        graphics.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
            java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        project(graphics, pose, 1, centerline);
        graphics.dispose();
        for (int x = 0; x < mask.getWidth(); x++) {
            int[] target = columnBounds(mask, x), source = columnBounds(paint, x);
            for (int y = target[0]; y < target[1]; y++) {
                int original = mask.getRGB(x, y);
                int sampleY = source[0] + (y - target[0]) * (source[1] - source[0])
                    / (target[1] - target[0]);
                int sampled = source[0] < source[1] ? paint.getRGB(x, sampleY) : 0;
                int pixel = original & 0xff000000;
                for (int shift = 0; shift < 24; shift += 8) {
                    int base = (original >>> shift) & 255;
                    int tone = (sampled >>> shift) & 255;
                    int value = sampled >>> 24 >= 96 ? (7 * base + tone) / 8 : base;
                    pixel |= value << shift;
                }
                mask.setRGB(x, y, pixel);
            }
        }
        return mask;
    }

    public static void main(String[] args) throws IOException {
        var reference = Path.of("reference");
        var originals = originalPoses(reference.resolve("roll-review.swf"));
        var artwork = Path.of("assets", "aircraft");
        var side = crop(ImageIO.read(artwork.resolve("tu95-supplied-side.png").toFile()));
        var keys = ImageIO.read(artwork.resolve("tu95-roll-key-poses.png").toFile());
        int half = keys.getHeight() / 2;
        var dorsal = crop(keys.getSubimage(0, 0, keys.getWidth(), half));
        var ventral = crop(keys.getSubimage(0, half, keys.getWidth(), keys.getHeight() - half));
        double sideAxis = fuselageAxis(side);
        double dorsalAxis = fuselageAxis(dorsal);
        double ventralAxis = fuselageAxis(ventral);
        var movie = new ByteArrayOutputStream();
        movie.write(rect(0, 0, 5000, 4000));
        VectorAircraft.little(movie, 24 * 256, 2);
        VectorAircraft.little(movie, FRAMES, 2);
        byte[] background = {0x26, 0x3c, 0x50};
        VectorAircraft.tag(movie, 9, background);
        int left = 49, top = AXIS_Y - SPRITE_HEIGHT / 2;
        var target = new VectorAircraft.Bounds(left, top, left + DISPLAY_WIDTH, top + SPRITE_HEIGHT);

        var sheet = new java.awt.image.BufferedImage(900, 738, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var grid = sheet.createGraphics();
        grid.setColor(new java.awt.Color(38, 60, 80));
        grid.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        grid.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
            java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        for (int i = 0; i < FRAMES; i++) {
            double angle = 2 * Math.PI * i / (FRAMES - 1);
            double bank = Math.cos(angle);
            double span = Math.sin(angle);
            var frame = new java.awt.image.BufferedImage(DISPLAY_WIDTH * RASTER_SCALE,
                SPRITE_HEIGHT * RASTER_SCALE, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var graphics = frame.createGraphics();
            graphics.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);

            // Foreshorten both wing and tail surfaces together, around the same axis
            // as the supplied side sprite. Inversion reuses the exact fuselage art.
            if (Math.abs(span) > .001) {
                boolean showTop = span > 0;
                project(graphics, showTop ? dorsal : ventral, Math.abs(span),
                    showTop ? dorsalAxis : ventralAxis);
            }
            if (Math.abs(bank) > .001) {

                project(graphics, side, bank, sideAxis);
            }
            graphics.dispose();
            var silhouette = originals.get(i == FRAMES - 1 ? 0 : i);
            frame = applySilhouette(frame, silhouette, fuselageAxis(silhouette));
            var visible = VectorAircraft.visibleBounds(frame);
            if (visible.top() == 0 || visible.bottom() == frame.getHeight()) {
                throw new IOException("Clipped roll frame " + (i + 1));
            }
            VectorAircraft.bitmapTag(movie, 1 + i, frame);
            VectorAircraft.tag(movie, 32, shape(FIRST_SHAPE_ID + i, 1 + i, frame.getWidth(), target));
            int x = i % 9 * 100, y = i / 9 * 82;
            grid.drawImage(frame, x + 5, y + 3, 90, 82, null);
            grid.setColor(java.awt.Color.WHITE);
            grid.drawString(Integer.toString(i + 1), x + 4, y + 13);
        }
        grid.dispose();
        ImageIO.write(sheet, "PNG", reference.resolve("tu95-roll-hd-frames.png").toFile());
        for (int i = 0; i < FRAMES; i++) {
            var placement = new ByteArrayOutputStream();
            placement.write(i == 0 ? 6 : 3);
            VectorAircraft.little(placement, 1, 2);
            VectorAircraft.little(placement, FIRST_SHAPE_ID + i, 2);
            if (i == 0) placement.write(0);
            VectorAircraft.tag(movie, 26, placement.toByteArray());
            VectorAircraft.little(movie, 1 << 6, 2);
        }
        VectorAircraft.little(movie, 0, 2);
        var result = new ByteArrayOutputStream();
        result.write(new byte[]{'C', 'W', 'S', 9});
        VectorAircraft.little(result, movie.size() + 8, 4);
        try (var compressed = new DeflaterOutputStream(result)) {
            movie.writeTo(compressed);
        }
        Files.write(reference.resolve("generated-roll-review.swf"), result.toByteArray());
    }
    static java.awt.image.BufferedImage poseArtwork(java.awt.image.BufferedImage sheet,
            java.awt.image.BufferedImage dorsal, int pose) throws IOException {
        int left = pose % GRID * sheet.getWidth() / GRID;
        int right = (pose % GRID + 1) * sheet.getWidth() / GRID;
        int top = pose / GRID * sheet.getHeight() / GRID;
        int bottom = (pose / GRID + 1) * sheet.getHeight() / GRID;
        var cell = sheet.getSubimage(left, top, right - left, bottom - top);
        if (Math.abs(pose - DORSAL_POSE) <= 1) {
            int column = pose - DORSAL_POSE + 1;
            int start = column * dorsal.getWidth() / 3;
            int end = (column + 1) * dorsal.getWidth() / 3;
            cell = dorsal.getSubimage(start, 0, end - start, dorsal.getHeight());
        }
        var bounds = VectorAircraft.visibleBounds(cell);
        return cell.getSubimage(bounds.left(), bounds.top(), bounds.width(), bounds.height());
    }
}
