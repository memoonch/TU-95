import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Random;
import javax.imageio.ImageIO;

final class TargetAirfieldArt {
    private static final int MISSION_FRAME = 30;
    private static final int AIRPORT = 539;
    private static final int TARGET = 2893;
    private static final int MARKER = 2894;
    private static final int MARKER_BITMAP = 2895;
    private static final int FIRST_EFFECT_BITMAP = 2896;
    private static final int LAST_EFFECT_BITMAP = 2902;
    private static final int BOMB = 268;
    private static final int FLASH = 1094;
    private static final int FIRST_DEBRIS = 1095;
    private static final int LAST_DEBRIS = 1097;
    private static final int EMBERS = 1099;
    private static final int SMOKE = 1105;
    private int effects;
    private boolean placementUpdated;

    static final class MissionPayload {
        private static final int ATTACHED_SHAPE = 568;
        private final BufferedImage art;
        private boolean releaseInstalled;
        private boolean mountInstalled;

        MissionPayload() throws IOException {
            var source = ImageIO.read(Path.of("assets/aircraft/mission-6-payload.png").toFile());
            if (source == null) throw new IOException("Missing Mission 6 payload artwork");
            var bounds = VectorAircraft.visibleBounds(source);
            var cropped = source.getSubimage(bounds.left(), bounds.top(), bounds.width(), bounds.height());
            int height = (int) Math.round(80.0 * cropped.getHeight() / cropped.getWidth());
            art = InstallAirportImage.texture(cropped, 0, cropped.getHeight(), 80, height);
        }

        boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag tag) throws IOException {
            if (tag.code() == 83 && tag.id() == BOMB) {
                var bounds = VectorAircraft.shapeBounds(tag.body());
                var released = new BufferedImage(bounds.width() / 5, bounds.height() / 5,
                    BufferedImage.TYPE_INT_ARGB);
                var g = released.createGraphics();
                try {
                    g.drawImage(art, (released.getWidth() - art.getWidth()) / 2,
                        (released.getHeight() - art.getHeight()) / 2, null);
                } finally {
                    g.dispose();
                }
                InstallAirportImage.putTexture(movie, BOMB, FIRST_EFFECT_BITMAP, released, bounds);
                releaseInstalled = true;
                return true;
            }
            if (tag.code() != 2 || tag.id() != ATTACHED_SHAPE) return false;

            var bounds = VectorAircraft.shapeBounds(tag.body());
            var mounted = new BufferedImage(bounds.width() / 5, bounds.height() / 5,
                BufferedImage.TYPE_INT_ARGB);
            var g = mounted.createGraphics();
            try {
                double fit = Math.min(mounted.getWidth() / (double) art.getHeight(),
                    mounted.getHeight() / (double) art.getWidth());
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.translate(mounted.getWidth() / 2.0, mounted.getHeight() / 2.0);
                // The original mount stores its nose-up art in the controller's coordinates.
                g.rotate(-Math.PI / 2);
                g.scale(fit, fit);
                g.drawImage(art, -art.getWidth() / 2, -art.getHeight() / 2, null);
            } finally {
                g.dispose();
            }
            InstallAirportImage.putTexture(movie, ATTACHED_SHAPE, FIRST_EFFECT_BITMAP + 1, mounted, bounds);
            mountInstalled = true;
            return true;
        }

        void verify() throws IOException {
            if (!releaseInstalled || !mountInstalled) throw new IOException("Missing Mission 6 payload artwork");
        }
    }

    boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag tag, int frame) throws IOException {
        int id = tag.id();
        int code = tag.code();
        if ((code == 39 && id == TARGET) || (code == 32 && id == MARKER)
                || (code == 36 && id >= MARKER_BITMAP && id <= LAST_EFFECT_BITMAP)) return true;
        if (frame == MISSION_FRAME && code == 26 && tag.body().length > 30
                && VectorAircraft.u16(tag.body(), 1) == 43
                && (VectorAircraft.u16(tag.body(), 3) == AIRPORT || VectorAircraft.u16(tag.body(), 3) == TARGET)
                && new String(tag.body(), StandardCharsets.ISO_8859_1).contains("enemyAirport\0")) {
            byte[] body = tag.body().clone();
            body[3] = (byte) TARGET;
            body[4] = (byte) (TARGET >>> 8);
            VectorAircraft.tag(movie, code, body);
            placementUpdated = true;
            return true;
        }
        if (code != 2 && code != 22 && code != 32 && code != 83) return false;
        if (id != BOMB && id != SMOKE && (id < FLASH || id > LAST_DEBRIS) && id != EMBERS) return false;

        var bounds = VectorAircraft.shapeBounds(tag.body());
        int width = (int) Math.ceil((bounds.right() - bounds.left()) / 20.0);
        int height = (int) Math.ceil((bounds.bottom() - bounds.top()) / 20.0);
        BufferedImage art;
        int bitmap;
        if (id == BOMB) {
            art = bomb(width, height, -bounds.left() / 20.0, -bounds.top() / 20.0);
            bitmap = FIRST_EFFECT_BITMAP;
        } else if (id == SMOKE) {
            art = InstallAirportImage.effectArt("target-smoke");
            bitmap = LAST_EFFECT_BITMAP;
        } else if (id == FLASH) {
            art = flash(width, height);
            bitmap = FIRST_EFFECT_BITMAP + 1;
        } else {
            art = sparks(width, height, id);
            bitmap = id == EMBERS ? LAST_EFFECT_BITMAP - 1 : FIRST_EFFECT_BITMAP + 2 + id - FIRST_DEBRIS;
        }
        InstallAirportImage.putTexture(movie, id, bitmap, art, bounds);
        effects++;
        return true;
    }

    void writeAirport(ByteArrayOutputStream movie, byte[] renovatedAirport) throws IOException {
        // The paint stays inside the runway bounds, so the airport's hit area is unchanged.
        InstallAirportImage.putTexture(movie, MARKER, MARKER_BITMAP, runwayPaint(),
            new VectorAircraft.Bounds(35 * 20, 223 * 20, 305 * 20, 231 * 20));
        var sprite = new ByteArrayOutputStream();
        VectorAircraft.little(sprite, TARGET, 2);
        sprite.write(renovatedAirport, 2, 2);
        for (var entry : InstallAirportImage.readTags(renovatedAirport, 4)) {
            if (entry.code() == 1) {
                InstallAirportImage.place(sprite, MARKER, 100, 0, 0);
                InstallAirportImage.place(sprite, MARKER, 101, 1000 * 20, 0);
            }
            sprite.write(entry.encoded());
        }
        VectorAircraft.tag(movie, 39, sprite.toByteArray());
    }

    private static BufferedImage runwayPaint() {
        var image = canvas(270, 8);
        var g = draw(image);
        try {
            g.setColor(new Color(30, 32, 30, 172));
            g.fillRoundRect(0, 0, 270, 8, 4, 4);
            g.setColor(new Color(238, 173, 99, 225));
            g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int x = 10; x <= 250; x += 20) {
                int direction = x < 130 ? 1 : -1;
                g.drawLine(x, 2, x + 5 * direction, 4);
                g.drawLine(x + 5 * direction, 4, x, 6);
            }
            g.draw(new Ellipse2D.Double(125, 1.6, 20, 4.8));
        } finally {
            g.dispose();
        }
        return image;
    }

    private static BufferedImage bomb(int width, int height, double x, double y) {
        var image = canvas(width, height);
        var g = draw(image);
        try {
            g.translate(x, y);
            var silhouette = new Path2D.Double();
            silhouette.moveTo(3, 7);
            silhouette.lineTo(2, 3);
            silhouette.lineTo(11, 3);
            silhouette.lineTo(13, 5);
            silhouette.quadTo(29, 3, 33, 8);
            silhouette.quadTo(29, 13, 13, 11);
            silhouette.lineTo(11, 13);
            silhouette.lineTo(2, 13);
            silhouette.lineTo(3, 9);
            silhouette.closePath();
            g.setPaint(new GradientPaint(0, 3, new Color(182, 186, 158), 0, 13, new Color(57, 63, 52)));
            g.fill(silhouette);
            g.setColor(new Color(35, 40, 35));
            g.setStroke(new BasicStroke(.65f));
            g.draw(silhouette);
            g.clip(silhouette);
            g.setColor(new Color(225, 168, 88));
            g.fillRect(24, 4, 2, 9);
            g.setColor(new Color(239, 230, 192, 184));
            g.drawLine(13, 6, 29, 6);
        } finally {
            g.dispose();
        }
        return image;
    }

    private static BufferedImage flash(int width, int height) {
        var image = canvas(width, height);
        var g = draw(image);
        try {
            for (int band = 0; band < 20; band++) {
                float amount = band / 19f;
                double span = width * (1 - amount * .12);
                double rise = height * (1 - amount * .88);
                g.setColor(new Color(255, 132 + Math.round(amount * 105), 67 + Math.round(amount * 147),
                    12 + Math.round(amount * 13)));
                g.fill(new Ellipse2D.Double((width - span) / 2, (height - rise) / 2, span, rise));
            }
        } finally {
            g.dispose();
        }
        return image;
    }

    private static BufferedImage sparks(int width, int height, int id) {
        var image = canvas(width, height);
        var g = draw(image);
        var random = new Random(53000L + id);
        try {
            int count = id == EMBERS ? 32 : 64;
            for (int i = 0; i < count; i++) {
                float x = 15 + random.nextFloat() * (width - 30);
                float y = height * (.15f + random.nextFloat() * .7f);
                float tail = 7 + random.nextFloat() * 31;
                float direction = (x - width / 2f) / width;
                g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setPaint(new GradientPaint(x, y, new Color(255, 197, 114, 215),
                    x - tail * direction, y + tail, new Color(203, 86, 42, 0)));
                g.draw(new java.awt.geom.Line2D.Float(x, y, x - tail * direction, y + tail));
                g.setColor(new Color(255, 226, 170, 202));
                g.fill(new Ellipse2D.Float(x - .8f, y - .8f, 1.6f, 1.6f));
            }
        } finally {
            g.dispose();
        }
        return image;
    }

    private static BufferedImage canvas(int width, int height) {
        return new BufferedImage(width * 2, height * 2, BufferedImage.TYPE_INT_ARGB);
    }

    private static Graphics2D draw(BufferedImage image) {
        var g = image.createGraphics();
        g.scale(2, 2);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        return g;
    }

    void verify() throws IOException {
        if (effects != 7 || !placementUpdated) throw new IOException("Missing Mission 6 target or sequence artwork");
    }
}
