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
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

final class RefuelingArt {
    private static final int FIRST_TANKER_FRAME = 1022;
    private static final int LAST_TANKER_FRAME = 1050;
    private static final int DROGUE = 670;
    private static final int DROGUE_BITMAP = 2861;
    private static final Color HOSE = new Color(64, 82, 91);

    static BufferedImage tutorialCard() throws IOException {
        var image = new BufferedImage(161 * 3, 84 * 3, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        try {
            g.scale(3, 3);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setColor(new Color(28, 39, 36));
            g.fillRect(0, 0, 161, 84);
            g.setPaint(new GradientPaint(0, 1, new Color(232, 251, 199), 0, 83, new Color(195, 223, 173)));
            g.fillRect(1, 1, 159, 82);

            var hose = new Path2D.Double();
            hose.moveTo(70, 57);
            hose.curveTo(90, 56, 83, 35, 101, 22);
            g.setColor(HOSE.darker());
            g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(hose);

            drawTutorialPlane(g, "tu95-supplied-side.png", 91, 8, 65);
            drawTutorialPlane(g, "refueling-fighter.png", 6, 45, 59);
            g.drawImage(drogue(), 61, 46, 74, 68, 0, 0, 85, 118, null);
        } finally {
            g.dispose();
        }
        return image;
    }

    private static void drawTutorialPlane(Graphics2D g, String name, int x, int y, int width) throws IOException {
        var art = ImageIO.read(Path.of("assets", "aircraft", name).toFile());
        var bounds = VectorAircraft.visibleBounds(art);
        int height = (int) Math.round(width * bounds.height() / (double) bounds.width());
        g.drawImage(art, x, y, x + width, y + height, bounds.left(), bounds.top(),
            bounds.right(), bounds.bottom(), null);
    }
    private final Map<Integer, byte[]> tankerSources = new HashMap<>();
    private int updated;

    RefuelingArt(List<InstallAirportImage.Tag> original) {
        for (var tag : original) {
            if (tag.code() == 2 && tag.id() >= FIRST_TANKER_FRAME && tag.id() <= LAST_TANKER_FRAME) {
                tankerSources.put(tag.id(), tag.body());
            }
        }
    }

    boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag tag) throws IOException {
        int id = tag.id();
        int code = tag.code();
        if (code == 36 && id == DROGUE_BITMAP) return true;
        if ((code == 2 || code == 32) && id == DROGUE) {
            InstallAirportImage.putTexture(movie, id, DROGUE_BITMAP, drogue(), VectorAircraft.shapeBounds(tag.body()));
        } else if (code == 2 && id >= FIRST_TANKER_FRAME && id <= LAST_TANKER_FRAME) {
            var source = tankerSources.get(id);
            if (source == null) throw new IOException("Missing original tanker frame " + id);
            VectorAircraft.tag(movie, code, tanker(source));
        } else if ((code == 46 && (id == 668 || id == 671)) || (code == 2 && id == 672)
                || (code == 84 && (id == 676 || id == 679)) || (code == 83 && (id == 677 || id == 680))) {
            VectorAircraft.tag(movie, code, hose(tag.body(), code));
        } else {
            return false;
        }
        updated++;
        return true;
    }

    static final class Fighter {
        private static final int BITMAP = 3174;
        private final BufferedImage art;
        private int installed;
        private boolean nozzleInstalled;

        Fighter() throws IOException {
            var source = javax.imageio.ImageIO.read(
                java.nio.file.Path.of("assets", "aircraft", "refueling-fighter.png").toFile());
            var bounds = VectorAircraft.visibleBounds(source);
            int width = 216;
            int height = (int)Math.round(width * bounds.height() / (double)bounds.width());
            art = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            var graphics = art.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                graphics.drawImage(source, 0, 0, width, height, bounds.left(), bounds.top(),
                    bounds.right(), bounds.bottom(), null);
            } finally {
                graphics.dispose();
            }
        }

        boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag tag) throws IOException {
            if (tag.code() == 2 && tag.id() == DROGUE) {
                InstallAirportImage.putTexture(movie, DROGUE, DROGUE_BITMAP, drogue(),
                    VectorAircraft.shapeBounds(tag.body()));
                nozzleInstalled = true;
                return true;
            }
            if (tag.code() != 2 || tag.id() < FIRST_TANKER_FRAME || tag.id() > LAST_TANKER_FRAME) return false;
            if (installed == 0) VectorAircraft.bitmapTag(movie, BITMAP, art);
            var bounds = VectorAircraft.shapeBounds(tag.body());
            // Keep the nose on the original right edge and the fighter body on the hose line.
            int height = (int)Math.round(bounds.width() * art.getHeight() / (double)art.getWidth());
            int top = bounds.top() + (bounds.height() - height) / 2 - 4 * 20;
            InstallAirportImage.putTextureShape(movie, tag.id(), BITMAP, art,
                new VectorAircraft.Bounds(bounds.left(), top, bounds.right(), top + height));
            installed++;
            return true;
        }

        void verify() throws IOException {
            if (!nozzleInstalled) throw new IOException("Missing refueling nozzle");
            if (installed != LAST_TANKER_FRAME - FIRST_TANKER_FRAME + 1) {
                throw new IOException("Missing friendly refueling aircraft frames");
            }
        }
    }
    private static byte[] tanker(byte[] body) throws IOException {
        int offset = 2 + VectorAircraft.rectLength(body[2]);
        int count = body[offset++] & 255;
        var result = new ByteArrayOutputStream();
        result.write(body, 0, offset);
        for (int i = 0; i < count; i++, offset += 4) {
            if (body[offset] != 0) throw new IOException("Unexpected tanker fill style");
            var source = new Color(body[offset + 1] & 255, body[offset + 2] & 255, body[offset + 3] & 255);
            if (source.getBlue() - source.getRed() < 14 && source.getRed() >= 148) {
                writeMetalFill(result, source.getRed());
            } else {
                result.write(0);
                var color = source.getBlue() - source.getRed() >= 14
                    ? new Color(source.getRed(), Math.min(255, source.getGreen() + 7), source.getBlue())
                    : new Color(source.getRed(), Math.min(255, source.getGreen() + 4), Math.min(255, source.getBlue() + 8));
                rgb(result, color);
            }
        }
        result.write(body, offset, body.length - offset);
        return result.toByteArray();
    }

    private static void writeMetalFill(ByteArrayOutputStream result, int tone) throws IOException {
        result.write(0x10); // Linear gradient with the same fill index and geometry.
        var matrix = new VectorAircraft.Bits();
        matrix.put(0, 1);
        matrix.put(1, 1);
        matrix.put(12, 5);
        matrix.put(-930, 12);
        matrix.put(930, 12);
        matrix.put(12, 5);
        matrix.put(0, 12);
        matrix.put(790, 12);
        result.write(matrix.finish());
        result.write(3);
        result.write(0);
        rgb(result, metal(tone - 20));
        result.write(104);
        rgb(result, metal(tone + 22));
        result.write(255);
        rgb(result, metal(tone - 31));
    }

    private static Color metal(int value) {
        return new Color(Math.clamp(value - 6, 0, 255), Math.clamp(value, 0, 255),
            Math.clamp(value + 7, 0, 255));
    }

    private static void rgb(ByteArrayOutputStream result, Color color) {
        result.write(color.getRed());
        result.write(color.getGreen());
        result.write(color.getBlue());
    }

    private static byte[] hose(byte[] body, int code) throws IOException {
        int offset = 2;
        int rectangles = switch (code) {
            case 46, 83 -> 2;
            case 84 -> 4;
            default -> 1;
        };
        for (int i = 0; i < rectangles; i++) offset += VectorAircraft.rectLength(body[offset]);
        switch (code) {
            case 2 -> {
                expect(body, offset, 1, 0);
                recolor(body, offset + 2);
            }
            case 46 -> {
                offset += 4;
                expect(body, offset, 1, 0);
                recolor(body, offset + 2);
                recolor(body, offset + 6);
            }
            case 83 -> {
                offset++;
                expect(body, offset, 0, 1);
                recolor(body, offset + 6);
            }
            case 84 -> {
                offset += 5;
                expect(body, offset, 0, 1);
                recolor(body, offset + 8);
                recolor(body, offset + 12);
            }
        }
        return body;
    }

    private static void expect(byte[] body, int offset, int count, int type) throws IOException {
        if ((body[offset] & 255) != count || (body[offset + 1] & 255) != type) {
            throw new IOException("Unexpected refueling hose style");
        }
    }

    private static void recolor(byte[] body, int offset) {
        body[offset] = (byte) HOSE.getRed();
        body[offset + 1] = (byte) HOSE.getGreen();
        body[offset + 2] = (byte) HOSE.getBlue();
    }

    private static BufferedImage drogue() {
        var image = new BufferedImage(85, 118, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.scale(4, 4);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            var basket = new Path2D.Double();
            basket.moveTo(6, 4.2);
            basket.curveTo(10, 5.8, 14, 10.8, 16.1, 13.7);
            basket.lineTo(17.8, 13.7);
            basket.lineTo(17.8, 15.7);
            basket.lineTo(15.7, 15.7);
            basket.curveTo(12, 19.4, 8, 23.3, 6, 25.2);
            basket.closePath();
            graphics.setPaint(new GradientPaint(0, 4, new Color(193, 207, 210), 0, 24, new Color(57, 75, 83)));
            graphics.fill(basket);
            graphics.setColor(new Color(42, 59, 67));
            graphics.setStroke(new BasicStroke(0.9f));
            graphics.draw(basket);
            graphics.setColor(new Color(231, 192, 108));
            graphics.setStroke(new BasicStroke(1.55f));
            graphics.draw(new Ellipse2D.Double(3.9, 4.2, 4.4, 21));
            graphics.setColor(new Color(228, 236, 232));
            graphics.setStroke(new BasicStroke(0.65f));
            graphics.drawLine(8, 9, 15, 14);
            graphics.drawLine(8, 15, 16, 15);
            graphics.drawLine(8, 21, 15, 16);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    void verify() throws IOException {
        if (updated != 37) throw new IOException("Missing tanker or refueling hose artwork");
    }
}
