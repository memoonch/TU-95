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

    public static void main(String[] args) throws IOException {
        var reference = Path.of("reference");
        var sheet = ImageIO.read(reference.resolve("tu95-full-roll-sheet.png").toFile());
        if (sheet == null) throw new IOException("Missing single-sheet roll artwork");
        var dorsal = ImageIO.read(reference.resolve("tu95-roll-dorsal.png").toFile());
        if (dorsal == null) throw new IOException("Missing top-view roll artwork");
        var movie = new ByteArrayOutputStream();
        movie.write(rect(0, 0, 5000, 4000));
        VectorAircraft.little(movie, 24 * 256, 2);
        VectorAircraft.little(movie, FRAMES, 2);
        VectorAircraft.tag(movie, 9, new byte[]{0x26, 0x3c, 0x50});

        for (int i = 0; i < POSES; i++) {
            var sprite = poseArtwork(sheet, dorsal, i);
            double scale = DISPLAY_WIDTH / (double)sprite.getWidth();
            int y = (int)Math.round(AXIS_Y - fuselageAxis(sprite) * scale);
            int height = (int)Math.ceil(sprite.getHeight() * scale);
            if (y < 0 || y + height > 200) throw new IOException("Roll pose outside the stage: " + (i + 1));
            var target = new VectorAircraft.Bounds(49, y, 49 + DISPLAY_WIDTH, y + height);
            VectorAircraft.bitmapTag(movie, 1 + i, sprite);
            VectorAircraft.tag(movie, 32, shape(FIRST_SHAPE_ID + i, 1 + i, sprite.getWidth(), target));
            System.out.printf("Pose %02d: native %d x %d, stage Y %d..%d%n",
                i + 1, sprite.getWidth(), sprite.getHeight(), y, y + height);
        }
        for (int i = 0; i < POSES; i++) {
            var placement = new ByteArrayOutputStream();
            placement.write(i == 0 ? 6 : 3);
            VectorAircraft.little(placement, 1, 2);
            VectorAircraft.little(placement, FIRST_SHAPE_ID + i, 2);
            if (i == 0) placement.write(0);
            VectorAircraft.tag(movie, 26, placement.toByteArray());
            for (int f = 0; f < hold(i); f++) VectorAircraft.little(movie, 1 << 6, 2);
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
