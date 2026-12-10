import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import javax.imageio.ImageIO;

final class AlternateAircraftArt {
    private static final int FIRST_SHAPE = 763;
    private static final int LAST_SHAPE = 781;
    private static final int FIRST_BITMAP = 2911;
    private static final int FIRST_TUMBLE = 704;
    private static final int LAST_TUMBLE = 760;
    private static final int FIRST_TUMBLE_BITMAP = 2921;
    private static final int DENSITY = 3;
    private final HashMap<Integer, byte[]> shapes = new HashMap<>();
    private final BufferedImage aircraft;
    private final VectorAircraft.Bounds aircraftBounds;
    private final BufferedImage[] tumbleViews = new BufferedImage[16];
    // The original sequence pitches through a full side-to-inverted turn.
    private static final int[] TUMBLE_ANGLE = {
        1, 3, 7, 12, 17, 22, 28, 35, 43, 50, 60, 71, 83, 94, 103,
        113, 123, 132, 141, 150, 160, 170, 177, 184, 188, 188, 185, 178, 172
    };
    private static final int[] TUMBLE_VIEW = {
        0, 0, 1, 2, 2, 3, 3, 5, 5, 6, 6, 5, 4, 4, 4,
        4, 4, 4, 4, 4, 4, 4, 4, 5, 5, 6, 6, 14, 15
    };
    private int installed;

    AlternateAircraftArt(List<InstallAirportImage.Tag> source) throws IOException {
        for (var tag : source) {
            if (tag.code() == 2 && (isPose(tag.id()) || isTumble(tag.id()))) shapes.put(tag.id(), tag.body());
        }
        aircraft = ImageIO.read(Path.of("assets/aircraft/tu95-side-game-hd.png").toFile());
        aircraftBounds = VectorAircraft.visibleBounds(aircraft);
        var sheet = ImageIO.read(Path.of("reference/tu95-full-roll-sheet.png").toFile());
        var dorsal = ImageIO.read(Path.of("reference/tu95-roll-dorsal.png").toFile());
        for (int view : TUMBLE_VIEW) {
            if (tumbleViews[view] == null) {
                tumbleViews[view] = view == 0
                    ? aircraft.getSubimage(aircraftBounds.left(), aircraftBounds.top(),
                        aircraftBounds.width(), aircraftBounds.height())
                    : ReviewGeneratedRoll.poseArtwork(sheet, dorsal, view);
            }
        }
    }

    private static boolean isPose(int id) {
        return id >= FIRST_SHAPE && id <= LAST_SHAPE && (id & 1) == 1;
    }

    private static boolean isTumble(int id) {
        return id >= FIRST_TUMBLE && id <= LAST_TUMBLE && (id & 1) == 0;
    }

    boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag tag) throws IOException {
        int id = tag.id();
        if (tag.code() == 36 && id >= FIRST_BITMAP && id < FIRST_TUMBLE_BITMAP + 29) return true;
        if ((tag.code() != 2 && tag.code() != 32) || !shapes.containsKey(id)) return false;
        byte[] shape = shapes.get(id).clone();
        int fill = 2 + VectorAircraft.rectLength(shape[2]);
        if (shape[fill] != 1 || ((shape[fill + 1] & 255) & 0xfc) != 0x40) {
            throw new IOException("Unexpected bitmap fill in alternate pose " + id);
        }
        int referenceId = VectorAircraft.u16(shape, fill + 2);
        var original = ImageIO.read(Path.of("reference/decompiled/images", referenceId + ".png").toFile());
        int bitmap = isTumble(id) ? FIRST_TUMBLE_BITMAP + (id - FIRST_TUMBLE) / 2
            : FIRST_BITMAP + (id - FIRST_SHAPE) / 2;
        VectorAircraft.bitmapTag(movie, bitmap, isTumble(id) ? fitTumble(original, (id - FIRST_TUMBLE) / 2) : fitPose(original, aircraft, aircraftBounds, 1));
        shape[fill + 1] &= ~2;
        shape[fill + 2] = (byte) bitmap;
        shape[fill + 3] = (byte) (bitmap >>> 8);
        VectorAircraft.scaleBitmapMatrix(shape, fill + 4, DENSITY);
        VectorAircraft.tag(movie, 2, shape);
        installed++;
        return true;
    }

    private record NoseReference(double x, double y, double length) {}

    private static NoseReference noseReference(BufferedImage image, double angle) throws IOException {
        var bounds = VectorAircraft.visibleBounds(image);
        double cos = Math.cos(angle), sin = Math.sin(angle);
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        for (int y = bounds.top(); y < bounds.bottom(); y++) {
            for (int x = bounds.left(); x < bounds.right(); x++) {
                if (image.getRGB(x, y) >>> 24 < 128) continue;
                double along = x * cos + y * sin;
                left = Math.min(left, along);
                right = Math.max(right, along);
            }
        }
        double length = right - left;
        double start = left + length * .85, end = left + length * .93;
        double total = 0;
        int count = 0;
        for (int y = bounds.top(); y < bounds.bottom(); y++) {
            for (int x = bounds.left(); x < bounds.right(); x++) {
                double along = x * cos + y * sin;
                if (along < start || along > end || image.getRGB(x, y) >>> 24 < 128) continue;
                total += y * cos - x * sin;
                count++;
            }
        }
        if (count == 0) throw new IOException("Missing fuselage behind the nose");
        return new NoseReference((start + end) / 2, total / count, length);
    }

    private BufferedImage fitTumble(BufferedImage original, int pose) throws IOException {
        return fitTumble(original, pose, tumbleViews[TUMBLE_VIEW[pose]]);
    }

    static BufferedImage fitApprovedTumble(BufferedImage original, int pose,
                                            BufferedImage[] approvedViews) throws IOException {
        int view = Math.round(TUMBLE_VIEW[pose] * .75f) % approvedViews.length;
        var art = approvedViews[view];
        var bounds = VectorAircraft.visibleBounds(art);
        return fitTumble(original, pose,
            art.getSubimage(bounds.left(), bounds.top(), bounds.width(), bounds.height()));
    }

    private static BufferedImage fitTumble(BufferedImage original, int pose, BufferedImage art)
            throws IOException {
        double angle = Math.toRadians(TUMBLE_ANGLE[pose]);
        var source = noseReference(art, 0);
        var target = noseReference(original, angle);
        double scale = DENSITY * target.length() / source.length();
        // Use the original only to locate the aircraft. Every visible pixel
        // comes from the remastered side, bank, or top-view art.
        var transform = new AffineTransform();
        transform.rotate(angle);
        transform.translate(DENSITY * target.x(), DENSITY * target.y());
        transform.scale(scale, scale);
        transform.translate(-source.x(), -source.y());
        var result = new BufferedImage(original.getWidth() * DENSITY, original.getHeight() * DENSITY,
            BufferedImage.TYPE_INT_ARGB);
        var footprint = transform.createTransformedShape(
            new Rectangle2D.Double(0, 0, art.getWidth(), art.getHeight())).getBounds2D();
        // Keep the full wings inside the original bitmap slot at steep angles.
        double dx = Math.max(2 - footprint.getMinX(), 0)
            - Math.max(footprint.getMaxX() - (result.getWidth() - 2), 0);
        double dy = Math.max(2 - footprint.getMinY(), 0)
            - Math.max(footprint.getMaxY() - (result.getHeight() - 2), 0);
        transform.preConcatenate(AffineTransform.getTranslateInstance(dx, dy));
        var graphics = result.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(art, transform, null);
        } finally {
            graphics.dispose();
        }
        return result;
    }

    static BufferedImage fitPose(BufferedImage original, BufferedImage aircraft,
                                 VectorAircraft.Bounds aircraftBounds, double verticalCompensation) throws IOException {
        var bounds = VectorAircraft.visibleBounds(original);
        var result = new BufferedImage(original.getWidth() * DENSITY, original.getHeight() * DENSITY,
            BufferedImage.TYPE_INT_ARGB);
        double sourceRear = fuselageTop(aircraft, aircraftBounds, .35);
        double sourceFront = fuselageTop(aircraft, aircraftBounds, .78);
        double targetRear = fuselageTop(original, bounds, .35);
        double targetFront = fuselageTop(original, bounds, .78);
        double angle = Math.atan2(targetFront - targetRear, .43 * bounds.width())
            - Math.atan2(sourceFront - sourceRear, .43 * aircraftBounds.width());
        double scale = DENSITY * bounds.width() / (double) aircraftBounds.width();
        // Register the same point on the fuselage in each slot. A single uniform
        // transform keeps the body, cockpit, wings and engine spacing intact.
        var transform = new AffineTransform();
        transform.translate(DENSITY * (bounds.left() + .78 * bounds.width()), DENSITY * targetFront);
        transform.rotate(angle);
        transform.scale(scale, scale);
        transform.translate(-aircraftBounds.left() - .78 * aircraftBounds.width(), -sourceFront);
        var graphics = result.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(aircraft, transform, null);
        } finally {
            graphics.dispose();
        }
        return result;
    }

    private static double fuselageTop(BufferedImage image, VectorAircraft.Bounds bounds, double fraction) {
        int start = bounds.left() + (int)(bounds.width() * (fraction - .025));
        int end = bounds.left() + (int)(bounds.width() * (fraction + .025));
        int sum = 0;
        for (int x = start; x <= end; x++) {
            int y = bounds.top();
            while (y < bounds.bottom() && (image.getRGB(x, y) >>> 24) < 128) y++;
            sum += y;
        }
        return sum / (double)(end - start + 1);
    }

    void verify() throws IOException {
        if (installed != 39) throw new IOException("Missing alternate aircraft pose artwork");
    }
}
