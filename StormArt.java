import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

final class StormArt {
    private static final int SKY_BITMAP = 84;
    private static final int SKY_SHAPE = 85;
    private static final int SKY_BITMAP_FILL = 24;
    private static final int WET_RUNWAY = 2951;
    private static final int WET_RUNWAY_BITMAP = 2952;
    private static final int AMBULANCE_SHAPE = 1075;
    private static final int AMBULANCE_BITMAP = 2953;
    private static final int FIRST_RAIN = 1067;
    private static final int LAST_RAIN = 1068;
    private static final int FIRST_HIGHLIGHT = 1070;
    private static final int LAST_HIGHLIGHT = 1072;
    private static final int FIRST_WEATHER_BITMAP = 2862;
    private static final int GROUND_RAIN_SPRITE = 1069;
    private static final int FIRST_STREAK_SHAPE = 2867;
    private static final int FIRST_STREAK_BITMAP = 2873;
    private static final int STREAK_SPRITE = 2879;
    private static final int STREAK_FRAMES = 6;
    private static final int RAIN_WIDTH = 680;
    private static final int RAIN_HEIGHT = 430;
    private final byte[] originalSkyShape;
    private final VectorAircraft.Bounds ambulanceBounds;
    private int updated;

    StormArt(Iterable<InstallAirportImage.Tag> original) throws IOException {
        byte[] sky = null;
        VectorAircraft.Bounds ambulance = null;
        for (var tag : original) {
            if (tag.id() == SKY_SHAPE && (tag.code() == 2 || tag.code() == 22 || tag.code() == 32)) {
                sky = tag.body();
            }
            if (tag.id() == AMBULANCE_SHAPE && tag.code() == 2) ambulance = VectorAircraft.shapeBounds(tag.body());
        }
        if (sky == null || ambulance == null) throw new IOException("Missing original storm artwork");
        originalSkyShape = sky;
        ambulanceBounds = ambulance;
    }

    boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag tag) throws IOException {
        return install(movie, tag, false);
    }

    boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag tag, boolean weatherOnly) throws IOException {
        int id = tag.id();
        int code = tag.code();
        if (code == 36 && id == AMBULANCE_BITMAP) return true;
        if ((code == 36 && id == WET_RUNWAY_BITMAP) || (code == 32 && id == WET_RUNWAY)) return true;
        if (code == 36 && id >= FIRST_WEATHER_BITMAP && id < FIRST_WEATHER_BITMAP + 5) return true;
        if ((code == 32 && id >= FIRST_STREAK_SHAPE && id < FIRST_STREAK_SHAPE + STREAK_FRAMES)
                || (code == 36 && id >= FIRST_STREAK_BITMAP && id < FIRST_STREAK_BITMAP + STREAK_FRAMES)
                || (code == 39 && id == STREAK_SPRITE)) return true;
        if (installSky(movie, tag, originalSkyShape)) {
            updated++;
            return true;
        } else if (!weatherOnly && (code == 2 || code == 32) && id == AMBULANCE_SHAPE) {
            InstallAirportImage.putTexture(movie, id, AMBULANCE_BITMAP, ambulance(), ambulanceBounds);
        } else if (!weatherOnly && code == 2 && (id == 1060 || id == 1063 || id == 1064)) {
            VectorAircraft.tag(movie, code, runwayLights(tag.body()));
        } else if (!weatherOnly && code == 39 && id == 1066) {
            InstallAirportImage.putTexture(movie, WET_RUNWAY, WET_RUNWAY_BITMAP, wetRunway(),
                new VectorAircraft.Bounds(280, 4440, 43320, 4620));
            VectorAircraft.tag(movie, 39, wetAirport(tag.body()));
        } else if ((code == 2 || code == 32 || code == 83) && id >= FIRST_RAIN && id <= LAST_RAIN) {
            var bounds = VectorAircraft.shapeBounds(tag.body());
            InstallAirportImage.putTexture(movie, id, FIRST_WEATHER_BITMAP + id - FIRST_RAIN,
                rain(bounds, id), bounds);
        } else if ((code == 2 || code == 32) && id >= FIRST_HIGHLIGHT && id <= LAST_HIGHLIGHT) {
            var bounds = VectorAircraft.shapeBounds(tag.body());
            InstallAirportImage.putTexture(movie, id, FIRST_WEATHER_BITMAP + 2 + id - FIRST_HIGHLIGHT,
                highlight(bounds, id - FIRST_HIGHLIGHT), bounds);
        } else if (code == 39 && id == GROUND_RAIN_SPRITE) {
            writeFallingRain(movie);
            VectorAircraft.tag(movie, 39, groundWithRain(tag.body()));
        } else {
            return false;
        }
        updated++;
        return true;
    }

    private static BufferedImage ambulance() {
        var image = new BufferedImage(96, 60, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        try {
            g.scale(4, 4);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            var body = new Path2D.Double();
            body.moveTo(1, 10.5);
            body.lineTo(1, 7);
            body.quadTo(1, 6, 2, 6);
            body.lineTo(5, 5.5);
            body.lineTo(7.5, 2.5);
            body.lineTo(22, 2.5);
            body.quadTo(23, 2.5, 23, 4);
            body.lineTo(23, 10.5);
            body.closePath();
            g.setPaint(new GradientPaint(0, 2, new Color(245, 246, 235), 0, 11, new Color(137, 154, 155)));
            g.fill(body);
            g.setColor(new Color(39, 53, 60));
            g.setStroke(new BasicStroke(.45f));
            g.draw(body);
            g.fillPolygon(new int[]{6, 8, 11, 11}, new int[]{6, 3, 3, 6}, 4);
            g.setColor(new Color(152, 46, 44));
            g.fillRect(2, 8, 20, 1);
            g.setColor(new Color(233, 229, 216));
            g.fillRoundRect(14, 4, 6, 6, 1, 1);
            g.setColor(new Color(176, 42, 42));
            g.fillRect(15, 6, 4, 2);
            g.fillRect(16, 5, 2, 4);
            g.fillRoundRect(11, 1, 3, 2, 1, 1);
            g.setColor(new Color(37, 42, 45));
            g.fillRoundRect(1, 10, 22, 2, 1, 1);
            for (int x : new int[]{4, 17}) {
                g.setColor(new Color(26, 31, 34));
                g.fillOval(x, 9, 5, 5);
                g.setColor(new Color(156, 166, 168));
                g.fillOval(x + 1, 10, 3, 3);
            }
            g.setColor(new Color(251, 226, 169));
            g.fillRect(1, 7, 2, 1);
        } finally {
            g.dispose();
        }
        return image;
    }

    private static byte[] runwayLights(byte[] source) throws IOException {
        byte[] result = source.clone();
        int at = 2 + VectorAircraft.rectLength(result[2]);
        int count = result[at++] & 255;
        for (int i = 0; i < count; i++) {
            if (result[at++] != 0) throw new IOException("Expected a solid runway light fill");
            boolean red = result[at + 1] == 0;
            result[at++] = (byte)(red ? 255 : 224);
            result[at++] = (byte)(red ? 99 : 243);
            result[at++] = (byte)(red ? 73 : 255);
        }
        return result;
    }

    private static BufferedImage wetRunway() {
        var image = new BufferedImage(2152, 27, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        try {
            g.setPaint(new GradientPaint(0, 0, new Color(58, 92, 111, 11),
                0, 27, new Color(9, 30, 43, 142)));
            g.fillRect(0, 0, image.getWidth(), image.getHeight());
            var random = new Random(1066);
            for (int i = 0; i < 155; i++) {
                int x = random.nextInt(image.getWidth());
                int y = 4 + random.nextInt(18);
                int end = x + 4 + random.nextInt(32);
                g.setPaint(new GradientPaint(x, y, new Color(158, 193, 204, 55),
                    end, y, new Color(158, 193, 204, 0)));
                g.drawLine(x, y, end, y);
            }
        } finally {
            g.dispose();
        }
        return image;
    }

    private static byte[] wetAirport(byte[] source) throws IOException {
        var out = new ByteArrayOutputStream();
        out.write(source, 0, 4);
        int installed = 0;
        for (var entry : InstallAirportImage.readTags(source, 4)) {
            if (entry.code() == 26 && entry.body().length >= 5 && (entry.body()[0] & 2) != 0) {
                byte[] placement = entry.body();
                int id = VectorAircraft.u16(placement, 3);
                if (id == WET_RUNWAY) continue;
                if (id == 539) {
                    byte[] name = "Airport\0".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
                    int nameOffset = placement.length - name.length;
                    if (placement[0] != 0x2e || nameOffset < 5
                            || !java.util.Arrays.equals(placement, nameOffset, placement.length, name, 0, name.length)) {
                        throw new IOException("Unexpected storm airport placement");
                    }
                    byte[] overlay = java.util.Arrays.copyOf(placement, nameOffset);
                    overlay[0] = 0x0e; // Keep the transform and color on the sheen.
                    overlay[1] = 2;
                    overlay[2] = 0;
                    overlay[3] = (byte) WET_RUNWAY;
                    overlay[4] = (byte)(WET_RUNWAY >>> 8);
                    out.write(entry.encoded());
                    VectorAircraft.tag(out, 26, overlay);
                    installed++;
                    continue;
                }
            }
            out.write(entry.encoded());
        }
        if (installed != 1) throw new IOException("Missing storm airport base");
        return out.toByteArray();
    }

    static boolean installSky(ByteArrayOutputStream movie, InstallAirportImage.Tag tag, byte[] originalShape)
            throws IOException {
        int id = tag.id();
        int code = tag.code();
        if (id == SKY_BITMAP && (code == 21 || code == 35 || code == 36)) {
            var bitmap = new ByteArrayOutputStream();
            VectorAircraft.little(bitmap, SKY_BITMAP, 2);
            bitmap.write(Files.readAllBytes(Path.of("assets/weather/storm-sky.jpg")));
            VectorAircraft.tag(movie, 21, bitmap.toByteArray());
            return true;
        }
        if (id == SKY_SHAPE && (code == 2 || code == 22 || code == 32)) {
            VectorAircraft.tag(movie, code, resizedSkyShape(originalShape));
            return true;
        }
        return false;
    }

    private static byte[] resizedSkyShape(byte[] shape) throws IOException {
        int fill = SKY_BITMAP_FILL;
        if ((shape[fill] & 255) != 0x43 || VectorAircraft.u16(shape, fill + 1) != SKY_BITMAP) {
            throw new IOException("Unexpected storm sky bitmap fill");
        }
        int start = fill + 3;
        int bit = start * 8;
        if (VectorAircraft.signedBits(shape, bit++, 1) == 0) throw new IOException("Missing sky scale");
        int scaleWidth = VectorAircraft.signedBits(shape, bit, 5) & 31;
        bit += 5;
        int xScale = VectorAircraft.signedBits(shape, bit, scaleWidth);
        int yScale = VectorAircraft.signedBits(shape, bit + scaleWidth, scaleWidth);
        bit += 2 * scaleWidth;
        if (VectorAircraft.signedBits(shape, bit++, 1) != 0) throw new IOException("Unexpected sky rotation");
        int translationWidth = VectorAircraft.signedBits(shape, bit, 5) & 31;
        bit += 5;
        int x = VectorAircraft.signedBits(shape, bit, translationWidth);
        int y = VectorAircraft.signedBits(shape, bit + translationWidth, translationWidth);
        int end = (bit + 2 * translationWidth + 7) / 8;
        var matrix = new VectorAircraft.Bits();
        matrix.put(1, 1);
        matrix.put(25, 5);
        matrix.put(xScale, 25);
        matrix.put(yScale * 5, 25); // The storm bitmap uses one fifth of the original height.
        matrix.put(0, 1);
        matrix.put(translationWidth, 5);
        matrix.put(x, translationWidth);
        matrix.put(y, translationWidth);
        var result = new ByteArrayOutputStream();
        result.write(shape, 0, fill);
        result.write(0x41);
        result.write(shape, fill + 1, 2);
        result.write(matrix.finish());
        result.write(shape, end, shape.length - end);
        return result.toByteArray();
    }

    private static BufferedImage rain(VectorAircraft.Bounds bounds, int phase) {
        int width = (int) Math.ceil(bounds.width() / 20.0);
        int height = (int) Math.ceil(bounds.height() / 20.0);
        var image = new BufferedImage(width * 2, height * 2, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.scale(2, 2);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            var generator = new Random(phase);
            for (int i = 0; i < 115; i++) {
                double x = generator.nextDouble() * width;
                double y = 1.4 + generator.nextDouble() * 1.8;
                double length = 1.2 + generator.nextDouble() * 8;
                graphics.setColor(new Color(179, 212, 223, 28 + generator.nextInt(61)));
                graphics.setStroke(new BasicStroke(0.45f + generator.nextFloat() * 0.5f, BasicStroke.CAP_ROUND,
                    BasicStroke.JOIN_ROUND));
                graphics.draw(new Line2D.Double(x, y, x + length, y + 0.35));
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static BufferedImage highlight(VectorAircraft.Bounds bounds, int phase) {
        int width = (int) Math.ceil(bounds.width() / 20.0);
        int height = (int) Math.ceil(bounds.height() / 20.0);
        var image = new BufferedImage(width * 3, height * 3, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.scale(3, 3);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            var streak = new Path2D.Double();
            streak.moveTo(width - 5, 2);
            streak.curveTo(width - 8, height * .31, width - 2, height * .44, width - 8, height * .68);
            streak.quadTo(width - 10, height * .83, 5 + phase, height - 5);
            graphics.setPaint(new GradientPaint(0, 0, new Color(172, 214, 231, 0), 0,
                height * .57f, new Color(173, 214, 229, 98)));
            graphics.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            graphics.draw(streak);
            graphics.setColor(new Color(221, 240, 245, 134));
            graphics.setStroke(new BasicStroke(1.35f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            graphics.draw(streak);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static void writeFallingRain(ByteArrayOutputStream movie) throws IOException {
        var bounds = new VectorAircraft.Bounds(-340 * 20, -RAIN_HEIGHT * 20, 340 * 20, 0);
        for (int phase = 0; phase < STREAK_FRAMES; phase++) {
            InstallAirportImage.putTexture(movie, FIRST_STREAK_SHAPE + phase, FIRST_STREAK_BITMAP + phase,
                fallingRain(phase), bounds);
        }
        var sprite = new ByteArrayOutputStream();
        VectorAircraft.little(sprite, STREAK_SPRITE, 2);
        VectorAircraft.little(sprite, STREAK_FRAMES, 2);
        for (int phase = 0; phase < STREAK_FRAMES; phase++) {
            if (phase > 0) VectorAircraft.tag(sprite, 28, new byte[]{1, 0});
            InstallAirportImage.place(sprite, FIRST_STREAK_SHAPE + phase, 1, 0, 0);
            VectorAircraft.tag(sprite, 1, new byte[0]);
        }
        VectorAircraft.tag(sprite, 0, new byte[0]);
        VectorAircraft.tag(movie, 39, sprite.toByteArray());
    }

    private static byte[] groundWithRain(byte[] original) throws IOException {
        var result = new ByteArrayOutputStream();
        result.write(original, 0, 4);
        boolean first = true;
        for (var record : InstallAirportImage.readTags(original, 4)) {
            byte[] body = record.body();
            if (record.code() == 26 && body.length >= 5 && (body[0] & 2) != 0
                    && VectorAircraft.u16(body, 3) == STREAK_SPRITE) continue;
            if (first && record.code() == 1) {
                InstallAirportImage.place(result, STREAK_SPRITE, 2, 0, 0);
                first = false;
            }
            result.write(record.encoded());
        }
        if (first) throw new IOException("Missing first ground rain frame");
        return result.toByteArray();
    }

    private static BufferedImage fallingRain(int phase) {
        var image = new BufferedImage(RAIN_WIDTH, RAIN_HEIGHT, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setStroke(new BasicStroke(0.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            var generator = new Random(24);
            for (int i = 0; i < 440; i++) {
                int fall = (generator.nextInt(120) + phase * 20) % 120;
                int y = fall + generator.nextInt(4) * 120 - 35;
                int x = Math.floorMod(generator.nextInt(RAIN_WIDTH) - fall * 3 / 10, RAIN_WIDTH);
                int length = 9 + generator.nextInt(14);
                int opacity = 24 + generator.nextInt(75);
                // Fade the upper boundary where the fixed ground layer ends.
                opacity = opacity * Math.clamp(y, 0, 85) / 85;
                graphics.setPaint(new GradientPaint(x, y, new Color(177, 210, 224, 0),
                    x - length / 3f, y + length, new Color(187, 220, 234, opacity)));
                graphics.draw(new Line2D.Double(x, y, x - length / 3.0, y + length));
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    void verify() throws IOException {
        verify(false);
    }

    void verify(boolean weatherOnly) throws IOException {
        if (updated != (weatherOnly ? 8 : 13)) throw new IOException("Missing Mission 3 weather, runway or ambulance artwork");
    }
}
