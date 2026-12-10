import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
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

final class CockpitFlaps {
    private static final int DENSITY = 3;
    private static final int SIZE = 83;
    private static final int CARD_BITMAP = 2526;
    private static final int CARD_SHAPE = 2527;
    private static final int TAKE_OFF_DEMO = 502;
    private static final VectorAircraft.Bounds BOX = new VectorAircraft.Bounds(0, 0, SIZE * 20, SIZE * 20);
    private static final Color INK = new Color(230, 239, 233);
    private static final Color AMBER = new Color(248, 194, 107);

    private enum Mode {
        TAKE_OFF(160, 161, 162, "TAKE OFF", 73.5, 58.0),
        NORMAL(167, 168, 169, "NORMAL", 74.0, 50.0),
        LAND(171, 172, 173, "LAND", 75.0, 66.0);

        final int bitmap;
        final int shape;
        final int sprite;
        final String label;
        final double tipX;
        final double tipY;

        Mode(int bitmap, int shape, int sprite, String label, double tipX, double tipY) {
            this.bitmap = bitmap;
            this.shape = shape;
            this.sprite = sprite;
            this.label = label;
            this.tipX = tipX;
            this.tipY = tipY;
        }
    }

    private static Graphics2D paint(BufferedImage image) {
        var graphics = image.createGraphics();
        graphics.scale(DENSITY, DENSITY);
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return graphics;
    }

    private static BufferedImage card() {
        var image = new BufferedImage(SIZE * DENSITY, SIZE * DENSITY, BufferedImage.TYPE_INT_ARGB);
        var graphics = paint(image);
        try {
            graphics.setColor(new Color(13, 24, 25, 180));
            graphics.fill(new RoundRectangle2D.Double(2, 3, 80, 79, 6, 6));
            graphics.setColor(new Color(138, 163, 152));
            graphics.fill(new RoundRectangle2D.Double(1, 1, 80, 80, 5, 5));
            graphics.setPaint(new GradientPaint(0, 2, new Color(60, 82, 80), 0, 80, new Color(28, 44, 45)));
            graphics.fill(new RoundRectangle2D.Double(2, 2, 78, 78, 4, 4));
            graphics.setPaint(new GradientPaint(0, 7, new Color(30, 48, 48), 0, 75, new Color(19, 31, 33)));
            graphics.fill(new RoundRectangle2D.Double(5.5, 6, 71, 69, 4, 4));
            graphics.setColor(new Color(94, 122, 115));
            graphics.setStroke(new BasicStroke(0.5f));
            graphics.draw(new Line2D.Double(12, 35, 70, 35));
            for (int x : new int[]{5, 77}) {
                for (int y : new int[]{5, 77}) {
                    graphics.setColor(new Color(14, 23, 24));
                    graphics.fill(new Ellipse2D.Double(x - 1.2, y - 1.2, 2.4, 2.4));
                    graphics.setColor(new Color(147, 174, 163));
                    graphics.draw(new Line2D.Double(x - 0.65, y + 0.35, x + 0.65, y - 0.35));
                }
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static BufferedImage diagram(Mode mode) {
        var image = new BufferedImage(SIZE * DENSITY, SIZE * DENSITY, BufferedImage.TYPE_INT_ARGB);
        var graphics = paint(image);
        try {
            graphics.setColor(INK);
            graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 8));
            float left = (SIZE - graphics.getFontMetrics().stringWidth(mode.label)) / 2f;
            graphics.drawString(mode.label, left, 29);

            var section = new Path2D.Double();
            section.moveTo(74.2, 50.1);
            section.curveTo(63, 43.7, 45, 40.3, 24.5, 41.5);
            section.curveTo(14.5, 41.8, 9.2, 44.4, 9.2, 46.4);
            section.curveTo(9.2, 49, 14.9, 50.1, 19.4, 50.1);
            section.closePath();
            graphics.setColor(new Color(47, 77, 76));
            graphics.fill(section);
            graphics.setColor(INK);
            graphics.setStroke(new BasicStroke(0.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            graphics.draw(section);

            var flap = new Path2D.Double();
            flap.moveTo(58.1, 49.9);
            flap.quadTo(65.1, mode.tipY - 4.6, mode.tipX, mode.tipY);
            flap.lineTo(67.2, 49.9);
            graphics.setColor(AMBER);
            graphics.setStroke(new BasicStroke(1.12f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            if (mode == Mode.NORMAL) {
                graphics.draw(new Line2D.Double(58.1, 50.1, mode.tipX, mode.tipY));
            } else {
                graphics.draw(flap);
            }
            graphics.fill(new Ellipse2D.Double(57.35, 49.2, 1.5, 1.5));
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static byte[] layerCard(InstallAirportImage.Tag sprite, Mode mode) throws IOException {
        var result = new ByteArrayOutputStream();
        result.write(sprite.body(), 0, 4);
        int diagrams = 0;
        int frames = 0;
        for (var record : InstallAirportImage.readTags(sprite.body(), 4)) {
            byte[] placement = record.body();
            if (record.code() == 26 && placement.length >= 5 && (placement[0] & 2) != 0) {
                int shape = VectorAircraft.u16(placement, 3);
                if (shape == CARD_SHAPE) continue;
                if (shape == mode.shape) {
                    placement[1] = 2;
                    placement[2] = 0;
                    VectorAircraft.tag(result, record.code(), placement);
                    diagrams++;
                    continue;
                }
            }
            if (record.code() == 1) {
                InstallAirportImage.place(result, CARD_SHAPE, 1, 0, 0);
                frames++;
            }
            result.write(record.encoded());
        }
        if (diagrams != 1 || frames != 1) throw new IOException("Unexpected flap artwork sprite " + sprite.id());
        return result.toByteArray();
    }

    static boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag record) throws IOException {
        int code = record.code();
        int id = record.id();
        if ((code == 36 && id == CARD_BITMAP) || (code == 32 && id == CARD_SHAPE)) return true;
        for (Mode mode : Mode.values()) {
            if (code == 36 && id == mode.bitmap) return true;
            if ((code == 2 || code == 32) && id == mode.shape) {
                InstallAirportImage.putTexture(movie, id, mode.bitmap, diagram(mode), BOX);
                return true;
            }
            if (code == 39 && id == mode.sprite) {
                if (mode == Mode.TAKE_OFF) InstallAirportImage.putTexture(movie, CARD_SHAPE, CARD_BITMAP, card(), BOX);
                VectorAircraft.tag(movie, code, layerCard(record, mode));
                return true;
            }
        }
        return false;
    }

    static boolean installTakeOffDemo(ByteArrayOutputStream movie, InstallAirportImage.Tag record) throws IOException {
        if (record.code() != 39 || record.id() != TAKE_OFF_DEMO) return false;
        VectorAircraft.tag(movie, 39, layerCard(record, Mode.TAKE_OFF));
        return true;
    }
}
