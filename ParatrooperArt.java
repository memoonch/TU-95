import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

final class ParatrooperArt {
    private static final int TROOPER = 103;
    private static final int FIRST_CANOPY = 106;
    private static final int LAST_CANOPY = 109;
    private static final int GROUND_MARKER = 1084;
    private static final int LANDING_ARROW = 1086;
    private static final int LANDING_CAPTION = 1087;
    private static final int TROOPER_ROW = 1089;
    private static final int FIRST_BITMAP = 2887;
    private static final int LAST_BITMAP = 2892;
    private static final Color AMBER = new Color(248, 195, 111);
    private static final Color RIM = new Color(23, 35, 31, 225);
    private final BufferedImage trooper;
    private final BufferedImage canopy;
    private final boolean replaceLandingMarkers;
    private int updated;
    private boolean canopyWritten;

    ParatrooperArt() throws IOException {
        this(true);
    }

    ParatrooperArt(boolean replaceLandingMarkers) throws IOException {
        this.replaceLandingMarkers = replaceLandingMarkers;
        trooper = InstallAirportImage.effectArt("paratrooper");
        canopy = InstallAirportImage.effectArt("parachute-canopy");
    }

    boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag tag) throws IOException {
        int id = tag.id();
        int code = tag.code();
        if (code == 36 && id >= FIRST_BITMAP && id <= LAST_BITMAP) {
            return replaceLandingMarkers || id <= FIRST_BITMAP + 1 || id == LAST_BITMAP;
        }
        if (code != 2 && code != 11 && code != 22 && code != 32) return false;
        if (!replaceLandingMarkers && id >= GROUND_MARKER && id <= LANDING_CAPTION) return false;
        if (id >= FIRST_CANOPY && id <= LAST_CANOPY) {
            if (!canopyWritten) {
                VectorAircraft.bitmapTag(movie, FIRST_BITMAP + 1, canopy);
                canopyWritten = true;
            }
            InstallAirportImage.putTextureShape(movie, id, FIRST_BITMAP + 1, canopy,
                VectorAircraft.shapeBounds(tag.body()));
        } else {
            BufferedImage image;
            int bitmap;
            switch (id) {
                case TROOPER -> { image = trooper; bitmap = FIRST_BITMAP; }
                case GROUND_MARKER -> { image = marker(); bitmap = FIRST_BITMAP + 2; }
                case LANDING_ARROW -> { image = arrow(); bitmap = FIRST_BITMAP + 3; }
                case LANDING_CAPTION -> { image = caption(); bitmap = FIRST_BITMAP + 4; }
                case TROOPER_ROW -> { image = trooperRow(); bitmap = LAST_BITMAP; }
                default -> { return false; }
            }
            InstallAirportImage.putTexture(movie, id, bitmap, image, VectorAircraft.shapeBounds(tag.body()));
        }
        updated++;
        return true;
    }

    private static Graphics2D draw(BufferedImage image) {
        var graphics = image.createGraphics();
        graphics.scale(3, 3);
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        return graphics;
    }

    private static BufferedImage marker() {
        var image = new BufferedImage(231 * 3, 121 * 3, BufferedImage.TYPE_INT_ARGB);
        var g = draw(image);
        try {
            var edge = new Ellipse2D.Double(20, 83, 196, 34);
            g.setColor(new Color(33, 44, 32, 132));
            g.fill(edge);
            g.setColor(RIM);
            g.setStroke(new BasicStroke(5));
            g.draw(edge);
            g.setColor(AMBER);
            g.setStroke(new BasicStroke(2.5f));
            g.draw(edge);
            g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                10, new float[]{6, 5}, 0));
            g.draw(new Ellipse2D.Double(56, 91, 124, 16));
            g.setStroke(new BasicStroke(1.5f));
            g.drawLine(110, 99, 126, 99);
            g.drawLine(118, 95, 118, 103);
        } finally {
            g.dispose();
        }
        return image;
    }

    private static BufferedImage arrow() {
        var image = new BufferedImage(294, 507, BufferedImage.TYPE_INT_ARGB);
        var g = draw(image);
        try {
            var arrow = new Path2D.Double();
            arrow.moveTo(8, 55);
            arrow.lineTo(90, 55);
            arrow.lineTo(49, 161);
            arrow.closePath();
            g.setColor(new Color(248, 195, 111, 54));
            g.fill(arrow);
            g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(RIM);
            g.draw(arrow);
            g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(AMBER);
            g.draw(arrow);
            g.drawLine(24, 8, 74, 8);
            g.drawLine(33, 20, 65, 20);
        } finally {
            g.dispose();
        }
        return image;
    }

    private static BufferedImage caption() {
        var image = new BufferedImage(480, 78, BufferedImage.TYPE_INT_ARGB);
        var g = draw(image);
        try {
            g.setColor(RIM);
            g.fillRoundRect(1, 1, 158, 24, 7, 7);
            g.setColor(AMBER);
            g.setStroke(new BasicStroke(1));
            g.drawRoundRect(2, 2, 155, 21, 6, 6);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
            String label = "LANDING SPOT!";
            g.drawString(label, (160 - g.getFontMetrics().stringWidth(label)) / 2, 18);
        } finally {
            g.dispose();
        }
        return image;
    }

    private BufferedImage trooperRow() {
        var image = new BufferedImage(130, 37, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            for (int x : new int[]{0, 26, 54, 82, 110}) g.drawImage(trooper, x, 1, 20, 36, null);
        } finally {
            g.dispose();
        }
        return image;
    }

    void verify() throws IOException {
        int expected = replaceLandingMarkers ? 9 : 6;
        if (updated != expected) throw new IOException("Missing Mission 5 paratrooper or landing marker artwork");
    }
}
