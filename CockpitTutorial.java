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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

final class CockpitTutorial {
    private static final int DENSITY = 3;
    private static final int FONT_ID = 282;
    private static final int FIRST_TEXT = 786;
    private static final int LAST_TEXT = 1009;
    private static final int FIRST_TEXT_BITMAP = 2600;
    private static final int PANEL_BITMAP = 784;
    private static final int CLOSED_PORTRAIT = 788;
    private static final int OPEN_PORTRAIT = 790;
    private static final int KEYBOARD_BITMAP = 840;
    private static final int SPEED_CARD = 851;
    private static final int SPEED_GAUGE = 186;
    private static final int TUTORIAL = 1011;
    private static final int LOW_FLIGHT_WARNING = 1005;
    private static final int FIRST_HIGHLIGHT = 2954;
    private static final int FIRST_HIGHLIGHT_BITMAP = 2960;
    private static final int HIGHLIGHT_COUNT = 6;
    private static final Color INK = new Color(232, 241, 236);
    private static final Color ACCENT = new Color(248, 195, 111);
    private static final Font CAPTION_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 17);

    private final Map<Integer, InstallAirportImage.Tag> captions = new LinkedHashMap<>();
    private final byte[] originalSpeedCard;
    private final byte[] originalTutorial;
    private final String glyphs;
    private final BufferedImage portraits;
    private int updatedCaptions;
    private final boolean originalStyle;
    private int updatedArt;
    private int updatedShapes;
    private int movedSpeedGauges;
    private int alignedHighlights;

    private record TextRun(int x, int y, String text, Color color) {}

    private static final class Bits {
        private final byte[] bytes;
        private int bit;

        Bits(byte[] bytes, int byteOffset) {
            this.bytes = bytes;
            this.bit = byteOffset * 8;
        }

        int read(int width) {
            return VectorAircraft.signedBits(bytes, advance(width), width) & ((1 << width) - 1);
        }

        int signed(int width) {
            return VectorAircraft.signedBits(bytes, advance(width), width);
        }

        private int advance(int width) {
            int start = bit;
            bit += width;
            return start;
        }

        int nextByte() {
            return (bit + 7) / 8;
        }
    }

    CockpitTutorial(List<InstallAirportImage.Tag> original) throws IOException {
        this(original, false);
    }

    CockpitTutorial(List<InstallAirportImage.Tag> original, boolean originalStyle) throws IOException {
        this.originalStyle = originalStyle;
        String codes = null;
        byte[] speedCard = null;
        byte[] tutorial = null;
        for (var record : original) {
            if (record.code() == 75 && record.id() == FONT_ID) codes = characterCodes(record.body());
            if (record.code() == 39 && record.id() == SPEED_CARD) speedCard = record.body();
            if (record.code() == 39 && record.id() == TUTORIAL) tutorial = record.body();
            if (record.code() == 11 && record.id() >= FIRST_TEXT && record.id() <= LAST_TEXT
                    && !CockpitHudPolish.isPauseArtwork(record.id())
                    && usesTutorialFont(record.body())) {
                captions.put(record.id(), record);
            }
        }
        if (codes == null || captions.isEmpty() || speedCard == null || tutorial == null) {
            throw new IOException("Missing original tutorial definitions");
        }
        originalSpeedCard = speedCard;
        originalTutorial = tutorial;
        glyphs = codes;
        portraits = ImageIO.read(Path.of("assets/cockpit",
            originalStyle ? "instructor-cartoon.png" : "instructor.png").toFile());
        if (portraits == null || portraits.getWidth() != 2 * portraits.getHeight()) {
            throw new IOException("Expected two square instructor portraits side by side");
        }
    }

    private static int matrixEnd(byte[] body) {
        var matrix = new Bits(body, 2 + VectorAircraft.rectLength(body[2]));
        if (matrix.read(1) != 0) matrix.read(matrix.read(5) * 2);
        if (matrix.read(1) != 0) matrix.read(matrix.read(5) * 2);
        matrix.read(matrix.read(5) * 2);
        return matrix.nextByte();
    }

    private static boolean usesTutorialFont(byte[] body) {
        int record = matrixEnd(body) + 2;
        return (body[record] & 8) != 0 && VectorAircraft.u16(body, record + 1) == FONT_ID;
    }

    private static String characterCodes(byte[] font) {
        int glyphCountOffset = 5 + (font[4] & 255);
        int count = VectorAircraft.u16(font, glyphCountOffset);
        int offsets = glyphCountOffset + 2;
        boolean wideOffsets = (font[2] & 8) != 0;
        boolean wideCodes = (font[2] & 4) != 0;
        int codeOffsetField = offsets + count * (wideOffsets ? 4 : 2);
        int codes = offsets + (wideOffsets
            ? VectorAircraft.u32(font, codeOffsetField) : VectorAircraft.u16(font, codeOffsetField));
        var chars = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            chars.append((char) (wideCodes ? VectorAircraft.u16(font, codes + i * 2) : font[codes + i] & 255));
        }
        return chars.toString();
    }

    private Map<Integer, List<TextRun>> lines(byte[] body) throws IOException {
        return lines(body, null);
    }

    private Map<Integer, List<TextRun>> lines(byte[] body, Map<Character, Integer> advances) throws IOException {
        int offset = matrixEnd(body);
        int glyphWidth = body[offset++] & 255;
        int advanceWidth = body[offset++] & 255;
        int x = 0;
        int y = 0;
        Color color = INK;
        var lines = new LinkedHashMap<Integer, List<TextRun>>();
        while (body[offset] != 0) {
            int flags = body[offset++] & 255;
            if ((flags & 8) != 0) {
                if (VectorAircraft.u16(body, offset) != FONT_ID) throw new IOException("Unexpected tutorial font");
                offset += 2;
            }
            if ((flags & 4) != 0) {
                color = body[offset] == 0x35 ? INK : ACCENT;
                offset += 3;
            }
            if ((flags & 1) != 0) {
                x = (short) VectorAircraft.u16(body, offset);
                offset += 2;
            }
            if ((flags & 2) != 0) {
                y = (short) VectorAircraft.u16(body, offset);
                offset += 2;
            }
            if ((flags & 8) != 0) offset += 2;
            int count = body[offset++] & 255;
            int start = x;
            var entries = new Bits(body, offset);
            var label = new StringBuilder(count);
            for (int i = 0; i < count; i++) {
                char glyph = glyphs.charAt(entries.read(glyphWidth));
                int advance = entries.signed(advanceWidth);
                label.append(glyph);
                if (advances != null && advance > 0) advances.merge(glyph, advance, Math::max);
                x += advance;
            }
            offset = entries.nextByte();
            lines.computeIfAbsent(y, ignored -> new ArrayList<>()).add(new TextRun(start, y,
                label.toString().toUpperCase(Locale.ROOT), color));
        }
        return lines;
    }

    private byte[] lowFlightWarning(byte[] original) throws IOException {
        var advances = new java.util.HashMap<Character, Integer>();
        for (var caption : captions.values()) lines(caption.body(), advances);
        var rows = new String[]{"don't fly too", "low when the", "bomb explodes."};
        var baselines = new ArrayList<>(lines(original).keySet());
        int spacing = baselines.get(1) - baselines.get(0);
        var bounds = VectorAircraft.shapeBounds(original);
        int style = matrixEnd(original) + 2;
        if ((original[style] & 255) != 0x8e) throw new IOException("Unexpected warning text style");
        var text = new ByteArrayOutputStream();
        VectorAircraft.little(text, LOW_FLIGHT_WARNING, 2);
        text.write(ReviewGeneratedRoll.rect(bounds.left(), bounds.top(), bounds.left() + 3600,
            bounds.bottom() + spacing));
        int matrix = 2 + VectorAircraft.rectLength(original[2]);
        text.write(original, matrix, style - matrix);
        text.write(original, style, 10);
        int glyphWidth = original[style - 2] & 255;
        int advanceWidth = original[style - 1] & 255;
        for (int row = 0; row < rows.length; row++) {
            if (row > 0) {
                text.write(0x83); // Reset the horizontal cursor and set the next baseline.
                VectorAircraft.little(text, 0, 2);
                VectorAircraft.little(text, baselines.get(0) + row * spacing, 2);
            }
            text.write(rows[row].length());
            var entries = new VectorAircraft.Bits();
            for (char character : rows[row].toCharArray()) {
                int index = glyphs.indexOf(character);
                Integer advance = advances.get(character);
                if (index < 0 || advance == null) throw new IOException("Missing warning glyph " + character);
                entries.put(index, glyphWidth);
                entries.put(advance, advanceWidth);
            }
            text.write(entries.finish());
        }
        text.write(0);
        return text.toByteArray();
    }

    private static Graphics2D paint(BufferedImage image) {
        var graphics = image.createGraphics();
        graphics.scale(DENSITY, DENSITY);
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        return graphics;
    }

    private BufferedImage caption(byte[] body, VectorAircraft.Bounds bounds) throws IOException {
        var matrix = new Bits(body, 2 + VectorAircraft.rectLength(body[2]));
        if (matrix.read(2) != 0) throw new IOException("Unexpected tutorial caption transform");
        int width = matrix.read(5);
        int translateX = matrix.signed(width);
        int translateY = matrix.signed(width);
        int pixelsWide = (int) Math.ceil(bounds.width() * DENSITY / 20.0);
        int pixelsHigh = (int) Math.ceil(bounds.height() * DENSITY / 20.0);
        var image = new BufferedImage(pixelsWide, pixelsHigh, BufferedImage.TYPE_INT_ARGB);
        var graphics = paint(image);
        try {
            graphics.scale(pixelsWide / (bounds.width() * DENSITY / 20.0),
                pixelsHigh / (bounds.height() * DENSITY / 20.0));
            graphics.setFont(CAPTION_FONT);
            var metrics = graphics.getFontMetrics();
            for (var line : lines(body).values()) {
                TextRun first = line.getFirst();
                float left = Math.max(0.1f, (first.x() + translateX - bounds.left()) / 20f);
                float baseline = (first.y() + translateY - bounds.top()) / 20f - 0.4f;
                int advance = line.stream().mapToInt(run -> metrics.stringWidth(run.text())).sum();
                double horizontalScale = Math.min(1.0, (bounds.width() / 20.0 - left - 0.2) / Math.max(1, advance));
                var row = (Graphics2D) graphics.create();
                try {
                    row.translate(left, baseline);
                    row.scale(horizontalScale, 1);
                    int x = 0;
                    for (var run : line) {
                        row.setColor(run.color());
                        row.drawString(run.text(), x, 0);
                        x += metrics.stringWidth(run.text());
                    }
                } finally {
                    row.dispose();
                }
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static BufferedImage originalPanel() throws IOException {
        var source = ImageIO.read(Path.of("assets/cockpit/tutorial-panel.png").toFile());
        if (source == null) throw new IOException("Unreadable generated tutorial panel");
        return InstallAirportImage.texture(source, 0, source.getHeight(), 285 * DENSITY, 107 * DENSITY);
    }

    private static BufferedImage panel() {
        var frame = new BufferedImage(285 * DENSITY, 107 * DENSITY, BufferedImage.TYPE_INT_ARGB);
        var graphics = paint(frame);
        try {
            graphics.setColor(new Color(17, 26, 28, 175));
            graphics.fill(new RoundRectangle2D.Double(2, 3, 282, 103, 8, 8));
            graphics.setColor(new Color(142, 163, 159));
            graphics.fill(new RoundRectangle2D.Double(1, 1, 282, 103, 8, 8));
            graphics.setPaint(new GradientPaint(0, 2, new Color(88, 110, 109),
                0, 104, new Color(45, 60, 62)));
            graphics.fill(new RoundRectangle2D.Double(2, 2, 280, 101, 7, 7));
            graphics.setPaint(new GradientPaint(0, 5, new Color(43, 59, 60),
                0, 99, new Color(26, 38, 40)));
            graphics.fill(new RoundRectangle2D.Double(5, 5, 274, 95, 5, 5));
            graphics.setColor(new Color(127, 151, 144));
            graphics.setStroke(new BasicStroke(0.65f));
            graphics.draw(new Line2D.Double(13, 8, 83, 8));
            graphics.draw(new Line2D.Double(13, 97.5, 83, 97.5));
            for (int x : new int[]{8, 275}) {
                for (int y : new int[]{8, 97}) {
                    graphics.setColor(new Color(16, 25, 26));
                    graphics.fill(new Ellipse2D.Double(x - 1.65, y - 1.65, 3.3, 3.3));
                    graphics.setColor(new Color(179, 194, 187));
                    graphics.draw(new Line2D.Double(x - 0.7, y + 0.55, x + 0.7, y - 0.55));
                }
            }
        } finally {
            graphics.dispose();
        }
        return frame;
    }

    private BufferedImage portrait(boolean talking) {
        var image = new BufferedImage(65 * DENSITY, 65 * DENSITY, BufferedImage.TYPE_INT_ARGB);
        var graphics = paint(image);
        try {
            graphics.setColor(new Color(137, 159, 152));
            graphics.fill(new RoundRectangle2D.Double(1, 1, 63, 63, 4, 4));
            graphics.setColor(new Color(17, 27, 28));
            graphics.fill(new RoundRectangle2D.Double(2, 2, 61, 61, 3, 3));
            graphics.setClip(new RoundRectangle2D.Double(3.5, 3.5, 58, 58, 3, 3));
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            int size = portraits.getHeight();
            int x = talking ? size : 0;
            graphics.drawImage(portraits.getSubimage(x, 0, size, size), 3, 3, 59, 59, null);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static BufferedImage keyboard() {
        var image = new BufferedImage(74 * DENSITY, 56 * DENSITY, BufferedImage.TYPE_INT_ARGB);
        var graphics = paint(image);
        try {
            for (int i = 0; i < 4; i++) {
                int x = i == 0 ? 28 : 8 + 20 * (i - 1);
                int y = i == 0 ? 8 : 28;
                graphics.setColor(new Color(113, 145, 137));
                graphics.fill(new RoundRectangle2D.Double(x, y, 18, 18, 3, 3));
                graphics.setPaint(new GradientPaint(0, y, new Color(69, 95, 91),
                    0, y + 18, new Color(29, 46, 46)));
                graphics.fill(new RoundRectangle2D.Double(x + 1, y + 1, 16, 16, 2, 2));
                var arrow = (Graphics2D) graphics.create();
                try {
                    arrow.translate(x + 9, y + 9);
                    arrow.rotate(i == 1 ? -Math.PI / 2 : i == 2 ? Math.PI : i == 3 ? Math.PI / 2 : 0);
                    var outline = new Path2D.Double();
                    outline.moveTo(0, -4.9);
                    outline.lineTo(4.1, -0.5);
                    outline.lineTo(1.5, -0.5);
                    outline.lineTo(1.5, 4.1);
                    outline.lineTo(-1.5, 4.1);
                    outline.lineTo(-1.5, -0.5);
                    outline.lineTo(-4.1, -0.5);
                    outline.closePath();
                    arrow.setColor(INK);
                    arrow.fill(outline);
                } finally {
                    arrow.dispose();
                }
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private record Highlight(double x, double y, double width, double height, double corner, boolean round) {
        static Highlight dial(int id) {
            var mount = CockpitGauges.mount(id);
            double radius = mount.radius() - 1.2;
            return new Highlight(mount.x() / 20.0 - radius, mount.y() / 20.0 - radius,
                2 * radius, 2 * radius, 0, true);
        }

        void write(ByteArrayOutputStream movie, int index) throws IOException {
            int left = (int)Math.floor(x - 3);
            int top = (int)Math.floor(y - 3);
            int right = (int)Math.ceil(x + width + 3);
            int bottom = (int)Math.ceil(y + height + 3);
            var image = new BufferedImage((right - left) * DENSITY, (bottom - top) * DENSITY,
                BufferedImage.TYPE_INT_ARGB);
            var g = image.createGraphics();
            try {
                g.scale(DENSITY, DENSITY);
                g.translate(-left, -top);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                var outline = round ? new Ellipse2D.Double(x, y, width, height)
                    : new RoundRectangle2D.Double(x, y, width, height, corner, corner);
                g.setColor(new Color(229, 46, 34, 75));
                g.setStroke(new BasicStroke(3.4f));
                g.draw(outline);
                g.setColor(new Color(255, 100, 79, 238));
                g.setStroke(new BasicStroke(1.35f));
                g.draw(outline);
            } finally {
                g.dispose();
            }
            InstallAirportImage.putTexture(movie, FIRST_HIGHLIGHT + index, FIRST_HIGHLIGHT_BITMAP + index,
                image, new VectorAircraft.Bounds(left * 20, top * 20, right * 20, bottom * 20));
        }
    }

    private void installHighlights(ByteArrayOutputStream movie) throws IOException {
        Highlight[] highlights = {
            Highlight.dial(186), Highlight.dial(189), Highlight.dial(193),
            new Highlight(-320.65, -212.75, 257.65, 82.5, 27, false),
            Highlight.dial(199), new Highlight(-40.85, -211.35, 78, 78, 4, false)
        };
        for (int i = 0; i < highlights.length; i++) highlights[i].write(movie, i);

        var sprite = new ByteArrayOutputStream();
        sprite.write(originalTutorial, 0, 4);
        int frame = 1;
        for (var child : InstallAirportImage.readTags(originalTutorial, 4)) {
            if (child.code() == 1) frame++;
            if (child.code() == 70 && frame >= 7 && frame <= 11) {
                byte[] body = child.body();
                int depth = VectorAircraft.u16(body, 2);
                int index = switch (frame) {
                    case 7 -> depth == 12 ? 0 : -1;
                    case 8 -> depth == 12 ? 1 : depth == 14 ? 2 : -1;
                    case 9 -> depth == 5 ? 3 : -1;
                    case 10 -> depth == 5 ? 4 : -1;
                    case 11 -> depth == 4 ? 5 : -1;
                    default -> -1;
                };
                if (index >= 0) {
                    if (index == 1) VectorAircraft.tag(sprite, 28, new byte[]{12, 0});
                    InstallAirportImage.place(sprite, FIRST_HIGHLIGHT + index, depth, 0, 0);
                    alignedHighlights++;
                    continue;
                }
            }
            sprite.write(child.encoded());
        }
        VectorAircraft.tag(movie, 39, sprite.toByteArray());
    }

    boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag record) throws IOException {
        int code = record.code();
        int id = record.id();
        if (originalStyle && code == 11 && id == LOW_FLIGHT_WARNING) {
            VectorAircraft.tag(movie, code, lowFlightWarning(record.body()));
            return true;
        }
        if ((code == 32 && id >= FIRST_HIGHLIGHT && id < FIRST_HIGHLIGHT + HIGHLIGHT_COUNT)
                || (code == 36 && id >= FIRST_HIGHLIGHT_BITMAP && id < FIRST_HIGHLIGHT_BITMAP + HIGHLIGHT_COUNT)) {
            return true;
        }
        if (code == 39 && id == TUTORIAL) {
            installHighlights(movie);
            return true;
        }
        if (code == 39 && id == SPEED_CARD) {
            var sprite = new ByteArrayOutputStream();
            sprite.write(originalSpeedCard, 0, 4);
            for (var child : InstallAirportImage.readTags(originalSpeedCard, 4)) {
                byte[] body = child.body();
                if (child.code() != 70 || (body[0] & 2) == 0
                        || VectorAircraft.u16(body, 4) != SPEED_GAUGE) {
                    sprite.write(child.encoded());
                    continue;
                }
                // Move the complete instrument, including its live readout and needle.
                var matrix = new Bits(body, 6);
                if (matrix.read(2) != 0) throw new IOException("Unexpected tutorial speed gauge transform");
                int width = matrix.read(5);
                int x = matrix.signed(width);
                int y = matrix.signed(width);
                var shifted = new VectorAircraft.Bits();
                shifted.put(0, 2);
                shifted.put(16, 5);
                shifted.put(x - 520, 16);
                shifted.put(y, 16);
                var placement = new ByteArrayOutputStream();
                placement.write(body, 0, 6);
                placement.write(shifted.finish());
                placement.write(body, matrix.nextByte(), body.length - matrix.nextByte());
                VectorAircraft.tag(sprite, child.code(), placement.toByteArray());
                movedSpeedGauges++;
            }
            VectorAircraft.tag(movie, code, sprite.toByteArray());
            return true;
        }
        if (code == 36) {
            if (id >= FIRST_TEXT_BITMAP && id <= FIRST_TEXT_BITMAP + LAST_TEXT - FIRST_TEXT) return true;
            BufferedImage art = switch (id) {
                case PANEL_BITMAP -> originalStyle ? originalPanel() : panel();
                case CLOSED_PORTRAIT -> portrait(false);
                case OPEN_PORTRAIT -> portrait(true);
                case KEYBOARD_BITMAP -> keyboard();
                default -> null;
            };
            if (art != null) {
                VectorAircraft.bitmapTag(movie, id, art);
                updatedArt++;
                return true;
            }
        }
        if (!originalStyle && captions.containsKey(id)) {
            if (code == 74) return true;
            if (code == 11 || code == 32) {
                byte[] text = captions.get(id).body();
                var bounds = VectorAircraft.shapeBounds(text);
                InstallAirportImage.putTexture(movie, id, FIRST_TEXT_BITMAP + id - FIRST_TEXT,
                    caption(text, bounds), bounds);
                updatedCaptions++;
                return true;
            }
        }
        int[] fills = switch (id) {
            case 785 -> new int[]{21};
            case 900 -> originalStyle ? new int[]{21, 62} : new int[]{21};
            case 789, 791 -> new int[]{20};
            case 841, 845, 857 -> new int[]{21, 62};
            default -> null;
        };
        if ((code == 2 || code == 22) && fills != null) {
            byte[] shape = record.body();
            for (int fill : fills) {
                if (shape[fill] == 0x43) {
                    InstallAirportImage.resizeBitmapMatrix(shape, fill + 3, DENSITY);
                    shape[fill] = 0x41;
                } else if (shape[fill] != 0x41) {
                    throw new IOException("Unexpected tutorial artwork fill " + id);
                }
            }
            VectorAircraft.tag(movie, code, shape);
            updatedShapes++;
            return true;
        }
        return false;
    }

    void verify() throws IOException {
        if (updatedArt != 4 || updatedShapes != 7 || updatedCaptions != (originalStyle ? 0 : captions.size())
                || movedSpeedGauges != 1 || alignedHighlights != HIGHLIGHT_COUNT) {
            throw new IOException("Missing tutorial artwork or captions");
        }
    }
}
