import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

final class CockpitGauges {
    private static final int SPEED_FACE = 179;
    private static final int SPEED_READOUT = 181;
    private static final int NEEDLE = 182;
    private static final int SPEED_GAUGE = 186;
    private static final int ALTITUDE_FACE = 187;
    private static final int ALTITUDE_READOUT = 188;
    private static final int ALTITUDE_GAUGE = 189;
    private static final int SMALL_DIAL_FACE = 191;
    private static final int SMALL_DIAL_NEEDLE = 192;
    private static final int SMALL_DIAL = 193;
    private static final int PATH_FACE = 195;
    private static final int PATH_GUIDE = 197;
    private static final int PATH_GAUGE = 199;
    private static final int SPEED_FACE_BITMAP = 2514;
    private static final int ALTITUDE_FACE_BITMAP = 2515;
    private static final int NEEDLE_BITMAP = 2516;
    private static final int SMALL_DIAL_FACE_BITMAP = 2522;
    private static final int SMALL_DIAL_NEEDLE_BITMAP = 2523;
    private static final int PATH_FACE_BITMAP = 2524;
    private static final int PATH_GUIDE_BITMAP = 2525;
    private static final int DENSITY = 3;
    private static final Color AMBER = new Color(248, 190, 97);
    private static final Color IVORY = new Color(237, 235, 213);
    private static final VectorAircraft.Bounds FACE_BOUNDS = new VectorAircraft.Bounds(-1070, -1090, 1250, 1230);

    // Centers are measured from the housing cutouts. Translate the whole instrument
    // so its live needle and readout stay registered with the face.
    record GaugeMount(int x, int y, int scale, double faceRadius) {
        double radius() { return faceRadius * scale / 65536; }
    }

    static GaugeMount mount(int id) {
        return switch (id) {
            case SPEED_GAUGE -> new GaugeMount(-5648, -1415, 63898, 46.7);
            case ALTITUDE_GAUGE -> new GaugeMount(-3128, -1401, 63898, 46.7);
            case SMALL_DIAL -> new GaugeMount(-4381, -1921, 66847, 20.1);
            case PATH_GAUGE -> new GaugeMount(-1841, -1915, 68813, 19.65);
            default -> null;
        };
    }

    static boolean mountInHousing(ByteArrayOutputStream movie, InstallAirportImage.Tag placement, int id)
            throws IOException {
        var mount = mount(id);
        if (mount == null) return false;
        byte[] body = placement.body();
        int bit = 5 * 8;
        if (VectorAircraft.signedBits(body, bit, 1) != 0) {
            bit += 1;
            int width = VectorAircraft.signedBits(body, bit, 5) & 31;
            bit += 5 + 2 * width;
        } else {
            bit++;
        }
        if (VectorAircraft.signedBits(body, bit++, 1) != 0) {
            throw new IOException("Unexpected instrument rotation in housing");
        }
        int width = VectorAircraft.signedBits(body, bit, 5) & 31;
        int end = (bit + 5 + 2 * width + 7) / 8;
        var matrix = new VectorAircraft.Bits();
        matrix.put(mount.scale() == 65536 ? 0 : 1, 1);
        if (mount.scale() != 65536) {
            matrix.put(18, 5);
            matrix.put(mount.scale(), 18);
            matrix.put(mount.scale(), 18);
        }
        matrix.put(0, 1);
        matrix.put(14, 5);
        matrix.put(mount.x(), 14);
        matrix.put(mount.y(), 14);
        var result = new ByteArrayOutputStream();
        result.write(body, 0, 5);
        result.write(matrix.finish());
        result.write(body, end, body.length - end);
        VectorAircraft.tag(movie, placement.code(), result.toByteArray());
        return true;
    }

    private static Graphics2D paint(BufferedImage image) {
        var graphics = image.createGraphics();
        graphics.scale(DENSITY, DENSITY);
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        return graphics;
    }

    private static void circle(Graphics2D graphics, double radius) {
        graphics.fill(new Ellipse2D.Double(-radius, -radius, radius * 2, radius * 2));
    }

    private static void bezel(Graphics2D graphics, double radius) {
        graphics.setColor(new Color(37, 47, 47));
        circle(graphics, radius);
        graphics.setPaint(new GradientPaint(0, (float) -radius + 1.7f, new Color(207, 220, 217),
            0, (float) radius - 1.7f, new Color(87, 105, 104)));
        circle(graphics, radius - 1.1);
        graphics.setColor(new Color(83, 102, 101));
        circle(graphics, radius - 3.3);
        graphics.setPaint(new GradientPaint(0, (float) -radius + 4.7f, new Color(43, 60, 62),
            0, (float) radius - 4.7f, new Color(18, 27, 29)));
        circle(graphics, radius - 4.1);
    }

    private static BufferedImage dial(boolean altitude) {
        var image = new BufferedImage(116 * DENSITY, 116 * DENSITY, BufferedImage.TYPE_INT_ARGB);
        var graphics = paint(image);
        try {
            graphics.translate(53.5, 54.5);
            bezel(graphics, 46.7);

            int intervals = altitude ? 36 : 20;
            for (int i = 0; i <= intervals; i++) {
                boolean major = i % (altitude ? 3 : 4) == 0;
                double angle = Math.toRadians(altitude ? 90 + i * 10 : 194 + 7.6 * i);
                double inner = major ? 35 : 38.1;
                double x = Math.cos(angle);
                double y = Math.sin(angle);
                graphics.setStroke(new BasicStroke(major ? 1.2f : 0.65f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                graphics.setColor(major ? IVORY : new Color(142, 165, 160));
                graphics.draw(new Line2D.Double(x * inner, y * inner, x * 40.1, y * 40.1));
            }

            double width = altitude ? 58 : 38;
            double top = altitude ? -18 : 4.2;
            graphics.setColor(new Color(111, 132, 128));
            graphics.fill(new RoundRectangle2D.Double(-width / 2, top, width, 14.4, 3, 3));
            graphics.setColor(new Color(8, 15, 16));
            graphics.fill(new RoundRectangle2D.Double(-width / 2 + 0.65, top + 0.65, width - 1.3, 13.1, 2, 2));
            graphics.setColor(new Color(13, 22, 24));
            circle(graphics, 4.15);
            graphics.setColor(new Color(124, 145, 140));
            circle(graphics, 2.95);
            graphics.setColor(new Color(35, 49, 50));
            circle(graphics, 2.25);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static BufferedImage smallInstrument(int id, VectorAircraft.Bounds bounds) {
        int width = (int) Math.ceil(bounds.width() / 20.0 * DENSITY);
        int height = (int) Math.ceil(bounds.height() / 20.0 * DENSITY);
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var graphics = paint(image);
        try {
            graphics.scale(width / (bounds.width() / 20.0 * DENSITY),
                height / (bounds.height() / 20.0 * DENSITY));
            graphics.translate(-bounds.left() / 20.0, -bounds.top() / 20.0);
            switch (id) {
                case SMALL_DIAL_FACE -> {
                    bezel(graphics, 20.1);
                    for (int tick = 0; tick < 16; tick++) {
                        boolean major = tick % 4 == 0;
                        double angle = Math.PI * tick / 8;
                        double inner = major ? 12.8 : 14.2;
                        double x = Math.cos(angle);
                        double y = Math.sin(angle);
                        graphics.setColor(major ? IVORY : new Color(141, 163, 158));
                        graphics.setStroke(new BasicStroke(major ? 0.95f : 0.65f, BasicStroke.CAP_ROUND,
                            BasicStroke.JOIN_ROUND));
                        graphics.draw(new Line2D.Double(x * inner, y * inner, x * 15.6, y * 15.6));
                    }
                    graphics.setColor(new Color(14, 23, 24));
                    circle(graphics, 2.6);
                    graphics.setColor(new Color(115, 136, 131));
                    circle(graphics, 1.55);
                }
                case SMALL_DIAL_NEEDLE -> {
                    var pointer = new Path2D.Double();
                    pointer.moveTo(-4.25, -0.85);
                    pointer.lineTo(0, -0.55);
                    pointer.lineTo(9.6, 1.65);
                    pointer.lineTo(9.9, 3.05);
                    pointer.lineTo(-0.2, 0.4);
                    pointer.closePath();
                    graphics.setPaint(new GradientPaint(-4, -1, AMBER, 5, 0, IVORY));
                    graphics.fill(pointer);
                }
                case PATH_FACE -> {
                    bezel(graphics, 19.65);
                    graphics.setColor(new Color(129, 155, 149));
                    graphics.setStroke(new BasicStroke(0.75f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    for (int offset : new int[]{-1, 1}) {
                        graphics.draw(new Line2D.Double(offset * 11.2, 0, offset * 15, 0));
                        graphics.draw(new Line2D.Double(offset * 11.8, -6.2, offset * 13.6, -7.2));
                        graphics.draw(new Line2D.Double(offset * 11.8, 6.2, offset * 13.6, 7.2));
                    }
                }
                case PATH_GUIDE -> {
                    graphics.setColor(IVORY);
                    graphics.setStroke(new BasicStroke(1.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    graphics.draw(new Line2D.Double(0.6, 0.55, 26.5, 0.55));
                    graphics.draw(new Line2D.Double(10, 1, 4.05, 36.3));
                    graphics.draw(new Line2D.Double(16.8, 1, 22.65, 36.85));
                    graphics.setColor(AMBER);
                    graphics.draw(new Line2D.Double(10, 0.55, 16.8, 0.55));
                }
                default -> throw new IllegalArgumentException("Unknown cockpit instrument " + id);
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static BufferedImage needle(VectorAircraft.Bounds bounds) {
        int width = (int) Math.ceil(bounds.width() / 20.0 * DENSITY);
        int height = (int) Math.ceil(bounds.height() / 20.0 * DENSITY);
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var graphics = paint(image);
        try {
            // The original animation places the tip near the bezel and the thicker end at the pivot.
            var pointer = new Path2D.Double();
            pointer.moveTo(0.15, 0.85);
            pointer.lineTo(8.3, 1.55);
            pointer.lineTo(34.5, 7.45);
            pointer.lineTo(35.05, 8.8);
            pointer.lineTo(33.7, 10.3);
            pointer.lineTo(7.9, 3.3);
            pointer.closePath();
            graphics.setPaint(new GradientPaint(7, 0, AMBER, 25, 6, IVORY));
            graphics.fill(pointer);
            graphics.setColor(new Color(45, 54, 50));
            graphics.setStroke(new BasicStroke(0.38f));
            graphics.draw(pointer);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static byte[] readout(InstallAirportImage.Tag record) throws IOException {
        byte[] body = record.body().clone();
        int options = 2 + VectorAircraft.rectLength(body[2]);
        if (VectorAircraft.u16(body, options) != 0x30ed && VectorAircraft.u16(body, options) != 0x308d) {
            throw new IOException("Unexpected cockpit readout format");
        }
        // The existing embedded numeric font, alignment and variable names still drive both displays.
        body[options + 2] = (byte) 196;
        body[options + 6] = (byte) 250;
        body[options + 7] = (byte) 237;
        return body;
    }

    private static byte[] gaugeTimeline(InstallAirportImage.Tag record) throws IOException {
        var result = new ByteArrayOutputStream();
        result.write(record.body(), 0, 4);
        int glassEdits = 0;
        int textEdits = 0;
        boolean small = record.id() == SMALL_DIAL || record.id() == PATH_GAUGE;
        int glassDepth = record.id() == SMALL_DIAL ? 3 : 6;
        for (var control : InstallAirportImage.readTags(record.body(), 4)) {
            byte[] body = control.body();
            if (control.code() != 26) {
                result.write(control.encoded());
                continue;
            }
            int depth = VectorAircraft.u16(body, 1);
            if (depth == glassDepth && body.length > 15 && (body[0] & 0x7f) == 0x0e
                    && VectorAircraft.u16(body, 3) == 185) {
                // The scaled glass uses an eight-byte matrix, the full-size glass a four-byte one.
                int color = (small ? 13 : 9) * 8;
                if ((VectorAircraft.signedBits(body, color, 6) & 63) != 0x1a) {
                    throw new IOException("Unexpected cockpit reflection color transform");
                }
                VectorAircraft.setBits(body, color + 6 + 3 * 10, 10, 0);
                VectorAircraft.tag(result, control.code(), body);
                glassEdits++;
            } else if (!small && depth == 3 && (body[0] == 6 || body[0] == 5)) {
                boolean initial = body[0] == 6;
                int matrix = (initial ? 5 : 3) * 8;
                if (VectorAircraft.signedBits(body, matrix, 2) != 0) {
                    throw new IOException("Unexpected cockpit readout placement matrix");
                }
                int width = VectorAircraft.signedBits(body, matrix + 2, 5) & 31;
                // Both placement records need to center the taller digits in the new window.
                int y = record.id() == SPEED_GAUGE ? (initial ? 62 : 58) : (initial ? -382 : -378);
                VectorAircraft.setBits(body, matrix + 7 + width, width, y);
                VectorAircraft.tag(result, control.code(), body);
                textEdits++;
            } else {
                result.write(control.encoded());
            }
        }
        if (glassEdits != 1 || textEdits != (small ? 0 : 2)) {
            throw new IOException("Missing cockpit gauge placements");
        }
        return result.toByteArray();
    }

    static boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag record) throws IOException {
        int code = record.code();
        int id = record.id();
        if ((code == 22 || code == 32) && (id == SPEED_FACE || id == ALTITUDE_FACE)) {
            boolean altitude = id == ALTITUDE_FACE;
            InstallAirportImage.putTexture(movie, id, altitude ? ALTITUDE_FACE_BITMAP : SPEED_FACE_BITMAP,
                dial(altitude), FACE_BOUNDS);
        } else if ((code == 2 || code == 32) && id == NEEDLE) {
            var bounds = VectorAircraft.shapeBounds(record.body());
            InstallAirportImage.putTexture(movie, id, NEEDLE_BITMAP, needle(bounds), bounds);
        } else if (code == 37 && (id == SPEED_READOUT || id == ALTITUDE_READOUT)) {
            VectorAircraft.tag(movie, code, readout(record));
        } else if (code == 39 && (id == SPEED_GAUGE || id == ALTITUDE_GAUGE || id == SMALL_DIAL || id == PATH_GAUGE)) {
            VectorAircraft.tag(movie, code, gaugeTimeline(record));
        } else {
            if (code != 2 && code != 32 && code != 83) return false;
            int bitmap = switch (id) {
                case SMALL_DIAL_FACE -> SMALL_DIAL_FACE_BITMAP;
                case SMALL_DIAL_NEEDLE -> SMALL_DIAL_NEEDLE_BITMAP;
                case PATH_FACE -> PATH_FACE_BITMAP;
                case PATH_GUIDE -> PATH_GUIDE_BITMAP;
                default -> 0;
            };
            if (bitmap == 0) return false;
            var bounds = VectorAircraft.shapeBounds(record.body());
            InstallAirportImage.putTexture(movie, id, bitmap, smallInstrument(id, bounds), bounds);
        }
        return true;
    }

    static boolean isBitmap(int id) {
        return (id >= SPEED_FACE_BITMAP && id <= NEEDLE_BITMAP)
            || (id >= SMALL_DIAL_FACE_BITMAP && id <= PATH_GUIDE_BITMAP);
    }
}
