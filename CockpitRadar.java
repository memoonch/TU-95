import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.ImageIO;

final class CockpitRadar {
    private static final int PANEL = 177;
    private static final int AIRPORT = 202;
    private static final int CONTACT = 205;
    private static final int CONTACT_RING = 206;
    private static final int PLAYER_LABEL = 209;
    private static final int SWEEP_LINE = 211;
    private static final int LANDING_MARKER = 231;
    private static final int TUTORIAL_BITMAP = 856;
    private static final int FIRST_BITMAP = 2517;
    private static final int LAST_BITMAP = 2521;
    private static final int DENSITY = 3;
    private static final Color AIRPORT_COLOR = new Color(246, 208, 129);
    private static final Color CONTACT_COLOR = new Color(173, 246, 228);
    private static final Color LANDING_COLOR = new Color(246, 230, 172);

    private static Graphics2D draw(BufferedImage image) {
        var graphics = image.createGraphics();
        graphics.scale(DENSITY, DENSITY);
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        return graphics;
    }

    private static BufferedImage panel() throws IOException {
        var housing = ImageIO.read(Path.of("assets/cockpit/housing.png").toFile());
        if (housing == null || housing.getWidth() != 310 * DENSITY || housing.getHeight() != 233 * DENSITY) {
            throw new IOException("Expected the registered 930 × 699 cockpit housing");
        }
        paintScreen(housing, 20.65, 18.65, 259.65, 84.5);
        var graphics = draw(housing);
        try {
            graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 6));
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setColor(new Color(226, 236, 230));
            panelLabel(graphics, "РАДАР", 209, 113);
            graphics.setFont(graphics.getFont().deriveFont(5.5f));
            panelLabel(graphics, "СКОРОСТЬ", 60, 215.3f);
            panelLabel(graphics, "ВЫСОТА", 185.85f, 215.6f);
        } finally {
            graphics.dispose();
        }
        return housing;
    }

    private static void panelLabel(Graphics2D graphics, String text, float center, float baseline) {
        graphics.drawString(text, center - graphics.getFontMetrics().stringWidth(text) / 2f, baseline);
    }

    private static BufferedImage tutorialPanel() throws IOException {
        var source = ImageIO.read(Path.of("reference/decompiled/images/856.png").toFile());
        if (source == null || source.getWidth() != 143 || source.getHeight() != 80) {
            throw new IOException("Expected the original 143 × 80 tutorial radar");
        }
        var image = InstallAirportImage.texture(source, 0, source.getHeight(),
            source.getWidth() * DENSITY, source.getHeight() * DENSITY);
        paintScreen(image, 6.2, 18.2, 130.3, 43.9);
        return image;
    }

    private static void paintScreen(BufferedImage image, double x, double y, double width, double height) {
        var graphics = draw(image);
        try {
            graphics.translate(x, y);
            graphics.scale(width / 259.65, height / 84.5);
            graphics.translate(-20.65, -18.65);
            var screen = new RoundRectangle2D.Double(20.65, 18.65, 259.65, 84.5, 29, 29);
            graphics.setColor(new Color(25, 42, 41));
            graphics.fill(screen);
            graphics.setClip(screen);
            graphics.setPaint(new GradientPaint(0, 19, new Color(26, 47, 45),
                0, 103, new Color(13, 30, 29)));
            graphics.fillRect(21, 19, 259, 84);

            for (int column = 0; column <= 12; column++) {
                double lineX = 21 + column * 21.6;
                boolean major = column % 3 == 0;
                gridLine(graphics, major, lineX, 19, lineX, 103);
            }
            for (int row = 1; row <= 4; row++) {
                double lineY = 19 + row * 16.8;
                gridLine(graphics, row == 2 || row == 4, 21, lineY, 280, lineY);
            }
            graphics.setColor(new Color(6, 16, 16, 170));
            graphics.setStroke(new BasicStroke(2.0f));
            graphics.draw(screen);
        } finally {
            graphics.dispose();
        }
    }

    private static void gridLine(Graphics2D graphics, boolean major,
                                 double x1, double y1, double x2, double y2) {
        graphics.setColor(major ? new Color(87, 134, 120, 155) : new Color(86, 129, 116, 80));
        graphics.setStroke(new BasicStroke(major ? 0.65f : 0.42f));
        graphics.draw(new Line2D.Double(x1, y1, x2, y2));
    }

    private static void polygon(Graphics2D graphics, double... points) {
        var outline = new Path2D.Double();
        outline.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) outline.lineTo(points[i], points[i + 1]);
        outline.closePath();
        graphics.fill(outline);
    }

    private static BufferedImage marker(int id, VectorAircraft.Bounds bounds) {
        var image = new BufferedImage((int) Math.ceil(bounds.width() * DENSITY / 20.0),
            (int) Math.ceil(bounds.height() * DENSITY / 20.0), BufferedImage.TYPE_INT_ARGB);
        var graphics = draw(image);
        try {
            switch (id) {
                case AIRPORT -> {
                    graphics.setColor(AIRPORT_COLOR);
                    graphics.fillRect(8, 18, 17, 2);
                    graphics.fillRect(20, 12, 5, 6);
                    polygon(graphics, 17, 9, 28, 9, 25, 13, 20, 13);
                    graphics.fillRect(22, 4, 1, 5);
                    graphics.fillRect(21, 5, 3, 1);
                    graphics.setColor(new Color(89, 67, 36));
                    graphics.fillRect(19, 10, 7, 1);
                }
                case CONTACT -> {
                    graphics.setColor(CONTACT_COLOR);
                    polygon(graphics, 3.5, 0.6, 6.4, 3.5, 3.5, 6.4, 0.6, 3.5);
                }
                case PLAYER_LABEL -> {
                    graphics.setFont(new Font(Font.MONOSPACED, Font.BOLD, 6));
                    graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                        RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    String label = "YOU";
                    graphics.setColor(CONTACT_COLOR);
                    graphics.drawString(label, (13 - graphics.getFontMetrics().stringWidth(label)) / 2f, 5);
                }
                case LANDING_MARKER -> {
                    graphics.setColor(LANDING_COLOR);
                    polygon(graphics, 12, 4, 16, 4, 16, 12, 19, 12, 14, 17, 9, 12, 12, 12);
                    graphics.fillRect(5, 17, 18, 2);
                }
                default -> throw new IllegalArgumentException("Unknown radar marker " + id);
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static byte[] radarStroke(InstallAirportImage.Tag record) throws IOException {
        byte[] shape = record.body();
        int from = record.id() == CONTACT_RING ? 0xf7c829 : 0xe8ad26;
        int to = record.id() == CONTACT_RING ? 0xa1decc : 0x729b89;
        // DefineShape4 stores shape bounds, edge bounds and flags before its style arrays.
        int edgeBounds = 2 + VectorAircraft.rectLength(shape[2]);
        int offset = edgeBounds + VectorAircraft.rectLength(shape[edgeBounds]) + 1;
        int rgb = offset + 6;
        int color = ((shape[rgb] & 255) << 16) | ((shape[rgb + 1] & 255) << 8) | (shape[rgb + 2] & 255);
        if (shape[offset] != 0 || shape[offset + 1] != 1 || VectorAircraft.u16(shape, offset + 4) != 0
                || (color != from && color != to)) {
            throw new IOException("Unexpected radar stroke definition " + record.id());
        }
        shape[rgb] = (byte) (to >> 16);
        shape[rgb + 1] = (byte) (to >> 8);
        shape[rgb + 2] = (byte) to;
        return shape;
    }

    static boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag record) throws IOException {
        int code = record.code();
        int id = record.id();
        if ((code == 35 || code == 36) && id == TUTORIAL_BITMAP) {
            VectorAircraft.bitmapTag(movie, id, tutorialPanel());
            return true;
        }
        if (code == 83 && (id == CONTACT_RING || id == SWEEP_LINE)) {
            VectorAircraft.tag(movie, code, radarStroke(record));
            return true;
        }
        if (code != 2 && code != 32) return false;
        int bitmap = switch (id) {
            case PANEL -> FIRST_BITMAP;
            case AIRPORT -> FIRST_BITMAP + 1;
            case CONTACT -> FIRST_BITMAP + 2;
            case PLAYER_LABEL -> FIRST_BITMAP + 3;
            case LANDING_MARKER -> LAST_BITMAP;
            default -> 0;
        };
        if (bitmap == 0) return false;
        var bounds = VectorAircraft.shapeBounds(record.body());
        InstallAirportImage.putTexture(movie, id, bitmap, id == PANEL ? panel() : marker(id, bounds), bounds);
        return true;
    }

    static boolean isBitmap(int id) {
        return id >= FIRST_BITMAP && id <= LAST_BITMAP;
    }
}
