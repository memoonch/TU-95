import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import javax.imageio.ImageIO;

class InstallAirportImage {
    private static final int GRASS_SHAPE = 2490;
    private static final int RUNWAY_SHAPE = 2491;
    private static final int GRASS_BITMAP = 2492;
    private static final int RUNWAY_BITMAP = 2493;
    private static final int HANGAR_SHAPE = 2494;
    private static final int HANGAR_BITMAP = 2495;
    private static final int HANGAR_REPEAT_X = 1138 * 20;
    private static final int SERVICE_SHAPE = 2496;
    private static final int ANNEX_SHAPE = 2497;
    private static final int ROOF_SHAPE = 2498;
    private static final int FIRST_FACADE_BITMAP = 2499;
    private static final int TOWER_BITMAP = 277;
    private static final int TOWER_SHAPE = 278;
    private static final int HILLS_BITMAP = 80;
    private static final int CLOUD_BITMAP = 81;
    private static final int PINE_BITMAP = 544;
    private static final int ACCESS_ROAD_BITMAP = 541;
    private static final int STAIRS_BITMAP = 1015;
    private static final int AIRPORT_STRIP_BITMAP = 537;
    private static final int FIRST_VEHICLE_SHAPE = 2502;
    private static final int FIRST_VEHICLE_BITMAP = 2506;
    private static final int FIRST_TERRAIN_BITMAP = 2510;
    private static final List<Integer> TERRAIN_SHAPES = List.of(543, 550, 552);
    private static final int WHEEL_BITMAP = 2513;
    private static final int WHEEL_SHAPE = 243;
    private static final int GEAR_BITMAP = 562;
    private static final int GEAR_SHAPE = 563;
    private static final int GEAR_DENSITY = 4;
    private static final int TREE_BITMAP = 546;
    private static final int BACKGROUND_DENSITY = 2;
    // Bitmap fill offsets in the original shapes, including style changes in shape 82.
    private static final Map<Integer, int[]> BACKGROUND_FILLS = Map.of(
        82, new int[]{54, 97, 141, 184, 228, 270, 315, 360, 405, 451},
        236, new int[]{21},
        557, new int[]{22},
        542, new int[]{22},
        545, new int[]{22},
        547, new int[]{22},
        548, new int[]{22, 67},
        549, new int[]{22, 67},
        551, new int[]{22, 67, 112, 157},
        1016, new int[]{10});
    private static final int ASPHALT_BOTTOM = 120;
    private static final int SHOW_FRAME = 1;
    private static final int PLACE_OBJECT = 26;
    private static final int REMOVE_OBJECT = 28;

    record Tag(int code, int id, byte[] body, byte[] encoded) {}
    record Facade(int shapeId, int width, int height, int[][] positions) {}

    private static final List<Facade> FACADES = List.of(
        new Facade(SERVICE_SHAPE, 135, 88, new int[][]{{93, 132}, {465, 132}, {990, 132}, {1603, 132}}),
        new Facade(ANNEX_SHAPE, 58, 36, new int[][]{{407, 184}, {1545, 184}}),
        new Facade(ROOF_SHAPE, 47, 18, new int[][]{
            {119, 114}, {491, 114}, {1016, 114}, {1629, 114},
            {340, 137}, {394, 137}, {1478, 137}, {1532, 137}
        }));

    // The four atlas cells are ordered tug, cart, truck, and boarding stairs.
    private static final List<Facade> VEHICLES = List.of(
        new Facade(FIRST_VEHICLE_SHAPE, 17, 10, new int[][]{{81, 211}, {939, 211}, {1089, 211}}),
        new Facade(FIRST_VEHICLE_SHAPE + 1, 17, 7, new int[][]{{168, 214}, {961, 214}}),
        new Facade(FIRST_VEHICLE_SHAPE + 2, 18, 12, new int[][]{{589, 209}}),
        new Facade(FIRST_VEHICLE_SHAPE + 3, 17, 29, new int[][]{{30, 192}, {48, 192}, {426, 192}, {453, 192}, {1719, 192}}));

    static BufferedImage cleanAirportStrip() throws IOException {
        var strip = ImageIO.read(Path.of("reference/decompiled/images/537.png").toFile());
        if (strip == null || strip.getWidth() != 2200 || strip.getHeight() != 246) {
            throw new IOException("Expected the original airport strip bitmap");
        }
        // Restore the fence tiles behind the parked props outside the new facades.
        for (int[] area : new int[][]{{29, 192, 66}, {80, 211, 93}, {600, 211, 608}, {938, 211, 980}}) {
            for (int x = area[0]; x < area[2]; x++) {
                for (int y = area[1]; y < 221; y++) {
                    strip.setRGB(x, y, strip.getRGB(72 + x % 4, y));
                }
            }
        }
        // The last row of the old props remains below the new building frontages.
        for (int x : new int[]{168, 426, 453, 589, 1089, 1719}) {
            int end = x == 589 ? 600 : x + 17;
            for (int px = x; px < end; px++) {
                strip.setRGB(px, 220, strip.getRGB(x - 1, 220));
            }
        }
        return strip;
    }

    static List<Tag> readTags(byte[] data, int offset) {
        var tags = new ArrayList<Tag>();
        while (offset < data.length) {
            int start = offset;
            int header = VectorAircraft.u16(data, offset);
            int length = header & 63;
            offset += 2;
            if (length == 63) {
                length = VectorAircraft.u32(data, offset);
                offset += 4;
            }
            int end = offset + length;
            tags.add(new Tag(header >> 6, length >= 2 ? VectorAircraft.u16(data, offset) : -1,
                java.util.Arrays.copyOfRange(data, offset, end), java.util.Arrays.copyOfRange(data, start, end)));
            offset = end;
        }
        return tags;
    }

    static BufferedImage texture(BufferedImage source, int top, int bottom, int width, int height) {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, 0, 0, width, height, 0, top, source.getWidth(), bottom, null);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    static BufferedImage scenery(String name, VectorAircraft.Slot slot) throws IOException {
        var image = ImageIO.read(Path.of("assets/airport", name).toFile());
        if (image == null) throw new IOException("Missing background image: " + name);
        return VectorAircraft.fitBitmap(image, VectorAircraft.visibleBounds(image), slot, BACKGROUND_DENSITY);
    }

    static BufferedImage accessRoad(BufferedImage original, BufferedImage runway) throws IOException {
        if (original == null || original.getWidth() != 170 || original.getHeight() != 231) {
            throw new IOException("Expected the original 170 × 231 access road bitmap");
        }
        int density = BACKGROUND_DENSITY;
        var image = new BufferedImage(original.getWidth() * density, original.getHeight() * density,
            BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int pixel = original.getRGB(x / density, y / density);
                if (y >= 114 * density && x < 32 * density) {
                    if (pixel == 0xff778483) {
                        // Sample the unmarked asphalt above the runway stripe, rotated along the road.
                        pixel = runway.getRGB(y - 114 * density + (x / 28) * 107, x % 28);
                    } else if (pixel == 0xffffffff) {
                        pixel = 0xffede9dc;
                    }
                }
                image.setRGB(x, y, pixel);
            }
        }
        return image;
    }

    static void blendTileEdges(BufferedImage image) {
        // Blend the edges symmetrically in premultiplied color so the join also matches in alpha.
        int width = image.getWidth();
        int feather = width / 24;
        for (int x = 0; x < feather; x++) {
            double distance = x / (double) feather;
            double blend = 0.5 * (1 - distance * distance * (3 - 2 * distance));
            for (int y = 0; y < image.getHeight(); y++) {
                int left = image.getRGB(x, y), right = image.getRGB(width - 1 - x, y);
                image.setRGB(x, y, mix(left, right, blend));
                image.setRGB(width - 1 - x, y, mix(right, left, blend));
            }
        }
    }

    static int mix(int first, int second, double blend) {
        double a = (first >>> 24) * (1 - blend);
        double b = (second >>> 24) * blend;
        if (a + b == 0) return 0;
        int color = (int) Math.round(a + b) << 24;
        for (int shift = 0; shift <= 16; shift += 8) {
            int channel = (int) Math.round((((first >>> shift) & 255) * a
                + ((second >>> shift) & 255) * b) / (a + b));
            color |= channel << shift;
        }
        return color;
    }

    static void resizeBackgroundMatrix(byte[] shape, int start) throws IOException {
        int bit = start * 8;
        if (VectorAircraft.signedBits(shape, bit++, 1) == 0) throw new IOException("Missing scenery bitmap scale");
        int width = VectorAircraft.signedBits(shape, bit, 5) & 31;
        bit += 5;
        for (int component = 0; component < 2; component++) {
            int value = VectorAircraft.signedBits(shape, bit, width);
            VectorAircraft.setBits(shape, bit, width, Math.round(value / (float) BACKGROUND_DENSITY));
            bit += width;
        }
        if (VectorAircraft.signedBits(shape, bit, 1) != 0) throw new IOException("Unexpected scenery bitmap rotation");
    }

    static byte[] backgroundShape(Tag original, Map<Integer, BufferedImage> bitmaps) throws IOException {
        byte[] shape = original.body().clone();
        for (int offset : BACKGROUND_FILLS.get(original.id())) {
            int bitmap = VectorAircraft.u16(shape, offset + 1);
            if (shape[offset] != 0x43 || !bitmaps.containsKey(bitmap)) {
                throw new IOException("Unexpected bitmap fill in scenery shape " + original.id());
            }
            shape[offset] = 0x41;
            resizeBackgroundMatrix(shape, offset + 3);
        }
        return shape;
    }

    static void gearLink(Graphics2D graphics, Color color, float width,
                         double x1, double y1, double x2, double y2) {
        graphics.setColor(color);
        graphics.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        graphics.draw(new Line2D.Double(x1, y1, x2, y2));
    }

    static BufferedImage landingGear(BufferedImage wheel) {
        // Use the original sprite coordinates for the mounts, axles and runway contact line.
        var gear = new BufferedImage(49 * GEAR_DENSITY, 11 * GEAR_DENSITY, BufferedImage.TYPE_INT_ARGB);
        var graphics = gear.createGraphics();
        try {
            graphics.scale(GEAR_DENSITY, GEAR_DENSITY);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BICUBIC);

            var shadow = new Color(34, 39, 44);
            var steel = new Color(100, 111, 121);
            var chrome = new Color(186, 196, 203);

            // The main strut joins a single bogie beam between the two main wheels.
            gearLink(graphics, shadow, 1.5f, 6.1, 1.1, 9.1, 1.1);
            gearLink(graphics, shadow, 1.4f, 10.4, 1.3, 7.5, 4.6);
            gearLink(graphics, steel, 0.6f, 10.3, 1.3, 7.6, 4.2);
            gearLink(graphics, shadow, 2.1f, 7.2, 1.2, 7.6, 4.8);
            gearLink(graphics, steel, 1.2f, 7.0, 1.35, 7.3, 4.3);
            gearLink(graphics, chrome, 0.65f, 7.1, 2.6, 7.3, 4.4);
            gearLink(graphics, shadow, 1.7f, 4.5, 5.8, 10.5, 5.8);
            gearLink(graphics, steel, 0.65f, 4.6, 5.4, 10.4, 5.4);

            // The nose wheel sits on a shorter angled fork with a visible piston.
            gearLink(graphics, shadow, 1.5f, 38.8, 1.1, 42.1, 1.1);
            gearLink(graphics, shadow, 1.25f, 39.4, 1.5, 42.8, 4.1);
            gearLink(graphics, steel, 0.55f, 39.7, 1.6, 42.6, 3.8);
            gearLink(graphics, shadow, 1.8f, 41.9, 1.2, 43.5, 5.7);
            gearLink(graphics, steel, 0.95f, 41.8, 1.4, 43.2, 5.1);
            gearLink(graphics, chrome, 0.55f, 42.2, 2.8, 42.9, 4.7);

            for (int left : new int[]{2, 8, 41}) {
                graphics.drawImage(wheel, left, 3, 5, 6, null);
            }
        } finally {
            graphics.dispose();
        }
        return gear;
    }

    static byte[] landingGearShape(Tag original) throws IOException {
        byte[] shape = original.body().clone();
        int fill = 20;
        if (shape[fill] != 0x43 || VectorAircraft.u16(shape, fill + 1) != GEAR_BITMAP) {
            throw new IOException("Unexpected landing gear bitmap fill");
        }
        shape[fill] = 0x41;
        int bit = (fill + 3) * 8;
        // This fill is rotated by 90 degrees. Scale both pairs and keep its translation.
        for (int group = 0; group < 2; group++) {
            if (VectorAircraft.signedBits(shape, bit++, 1) == 0) {
                throw new IOException("Unexpected landing gear bitmap matrix");
            }
            int width = VectorAircraft.signedBits(shape, bit, 5) & 31;
            bit += 5;
            for (int component = 0; component < 2; component++) {
                int value = VectorAircraft.signedBits(shape, bit, width);
                VectorAircraft.setBits(shape, bit, width, Math.round(value / (float) GEAR_DENSITY));
                bit += width;
            }
        }
        return shape;
    }

    static byte[] decompress(byte[] file) throws IOException {
        if (file[0] != 'C' || file[1] != 'W' || file[2] != 'S') throw new IOException("Expected CWS");
        try (var stream = new InflaterInputStream(new ByteArrayInputStream(file, 8, file.length - 8))) {
            return stream.readAllBytes();
        }
    }

    static void putTexture(ByteArrayOutputStream movie, int shapeId, int bitmapId,
                           BufferedImage image, VectorAircraft.Bounds area) throws IOException {
        VectorAircraft.bitmapTag(movie, bitmapId, image);
        putTextureShape(movie, shapeId, bitmapId, image, area);
    }

    static void putTextureShape(ByteArrayOutputStream movie, int shapeId, int bitmapId,
                                BufferedImage image, VectorAircraft.Bounds area) throws IOException {
        var body = new ByteArrayOutputStream();
        VectorAircraft.little(body, shapeId, 2);
        var bounds = new VectorAircraft.Bits();
        bounds.put(17, 5);
        for (int coordinate : new int[]{area.left(), area.right(), area.top(), area.bottom()}) {
            bounds.put(coordinate, 17);
        }
        body.write(bounds.finish());
        body.write(1);
        writeBitmapFill(body, bitmapId, image, area);
        body.write(0);
        var edges = new VectorAircraft.Bits();
        edges.put(4, 4);
        edges.put(0, 4);
        VectorAircraft.contour(edges, List.of(
            new VectorAircraft.Point(area.left(), area.top()),
            new VectorAircraft.Point(area.right(), area.top()),
            new VectorAircraft.Point(area.right(), area.bottom()),
            new VectorAircraft.Point(area.left(), area.bottom())), 1);
        edges.put(0, 6);
        body.write(edges.finish());
        VectorAircraft.tag(movie, 32, body.toByteArray());
    }

    static void writeBitmapFill(ByteArrayOutputStream body, int bitmapId,
                                BufferedImage image, VectorAircraft.Bounds area) throws IOException {
        body.write(0x41);
        VectorAircraft.little(body, bitmapId, 2);
        var matrix = new VectorAircraft.Bits();
        matrix.put(1, 1);
        matrix.put(22, 5);
        matrix.put(Math.round(area.width() * 65536f / image.getWidth()), 22);
        matrix.put(Math.round(area.height() * 65536f / image.getHeight()), 22);
        matrix.put(0, 1);
        matrix.put(17, 5);
        matrix.put(area.left(), 17);
        matrix.put(area.top(), 17);
        body.write(matrix.finish());
    }

    static BufferedImage terrainTexture(BufferedImage source, VectorAircraft.Bounds area, Color tint) {
        var image = texture(source, 0, source.getHeight(), Math.round(area.width() / 10f),
            Math.round(area.height() / 10f));
        if (tint != null) {
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int earth = image.getRGB(x, y);
                    int luma = ((earth >> 16 & 255) * 3 + (earth >> 8 & 255) * 6 + (earth & 255)) / 10;
                    int shade = (luma - 112) * 3 / 5 - 12 * y / image.getHeight();
                    image.setRGB(x, y, new Color(tint.getRed() + shade, tint.getGreen() + shade,
                        tint.getBlue() + shade).getRGB());
                }
            }
        }
        // Feather only the two long edges of the original curve. The horizon stays crisp.
        var banks = new Path2D.Double();
        banks.moveTo(-704.3, -2.1);
        banks.quadTo(-787.75, 44.85, -776.4, 137.4);
        banks.quadTo(-773.85, 158.25, -763.2, 176.7);
        banks.lineTo(-760.3, 181.7);
        banks.quadTo(-727.1, 236.9, -672.3, 270.5);
        banks.lineTo(-656.7, 279.45);
        banks.moveTo(-521.9, -2.1);
        banks.quadTo(-547.35, 8, -567.65, 26.25);
        banks.quadTo(-617.2, 70.75, -582, 127.25);
        banks.quadTo(-557.75, 164.9, -522.8, 193);
        banks.lineTo(-422.45, 279.45);
        var graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.scale(image.getWidth() * 20.0 / area.width(), image.getHeight() * 20.0 / area.height());
            graphics.translate(-area.left() / 20.0, -area.top() / 20.0);
            if (tint == null) {
                graphics.setColor(new Color(124, 134, 78, 120));
                graphics.setStroke(new BasicStroke(13, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                graphics.draw(banks);
            } else {
                var ruts = new Path2D.Double();
                // The wheel marks follow the bend and spread apart toward the foreground.
                for (int side : new int[]{-1, 1}) {
                    ruts.moveTo(-613 + side * 24, -4);
                    ruts.curveTo(-711 + side * 27, 49, -706 + side * 29, 107, -680 + side * 32, 139);
                    ruts.curveTo(-649 + side * 36, 195, -582 + side * 39, 242, -538 + side * 44, 281);
                }
                graphics.setColor(new Color(45, 37, 24, 25));
                graphics.setStroke(new BasicStroke(16, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                graphics.draw(ruts);
                graphics.setColor(new Color(54, 44, 28, 24));
                graphics.setStroke(new BasicStroke(9, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                graphics.draw(ruts);
            }
            graphics.setColor(Color.WHITE);
            for (int width : new int[]{10, 7, 4, 2}) {
                graphics.setComposite(AlphaComposite.DstOut.derive(0.42f));
                graphics.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                graphics.draw(banks);
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    static void putTerrain(ByteArrayOutputStream movie, Tag original, int variant,
                           BufferedImage dirt, BufferedImage water) throws IOException {
        var area = VectorAircraft.shapeBounds(original.body());
        Color tint = switch (variant) {
            case 0 -> new Color(134, 117, 99);
            case 1 -> new Color(132, 137, 86);
            default -> null;
        };
        var image = terrainTexture(tint == null ? water : dirt, area, tint);
        var shape = original.body();
        int fill = 2 + VectorAircraft.rectLength(shape[2]);
        // All three original shapes share one linear gradient with the same matrix and two RGB stops.
        int gradientSize = 21;
        if (shape[fill] != 1 || shape[fill + 1] != 0x10
                || shape[fill + gradientSize] != 0) {
            throw new IOException("Unexpected terrain gradient in shape " + original.id());
        }
        int bitmap = FIRST_TERRAIN_BITMAP + variant;
        VectorAircraft.bitmapTag(movie, bitmap, image);
        var body = new ByteArrayOutputStream();
        body.write(shape, 0, fill + 1);
        writeBitmapFill(body, bitmap, image, area);
        body.write(shape, fill + gradientSize, shape.length - fill - gradientSize);
        VectorAircraft.tag(movie, 2, body.toByteArray());
    }

    static void place(ByteArrayOutputStream body, int shapeId, int depth, int x, int y) throws IOException {
        var object = new ByteArrayOutputStream();
        object.write(6);
        VectorAircraft.little(object, depth, 2);
        VectorAircraft.little(object, shapeId, 2);
        var matrix = new VectorAircraft.Bits();
        matrix.put(0, 1);
        matrix.put(0, 1);
        matrix.put(x == 0 && y == 0 ? 0 : 17, 5);
        if (x != 0 || y != 0) {
            matrix.put(x, 17);
            matrix.put(y, 17);
        }
        object.write(matrix.finish());
        VectorAircraft.tag(body, PLACE_OBJECT, object.toByteArray());
    }

    static byte[] putOverlay(Tag sprite, int shapeId) throws IOException {
        var body = new ByteArrayOutputStream();
        body.write(sprite.body(), 0, 4);
        int frame = 0;
        for (Tag record : readTags(sprite.body(), 4)) {
            if ((record.code() == PLACE_OBJECT && record.body().length >= 5
                    && (record.body()[0] & 2) != 0
                    && (VectorAircraft.u16(record.body(), 3) == shapeId
                        || (VectorAircraft.u16(record.body(), 3) >= HANGAR_SHAPE
                            && VectorAircraft.u16(record.body(), 3) < FIRST_VEHICLE_BITMAP)))
                || (record.code() == REMOVE_OBJECT && record.id() == 2)) {
                continue;
            }
            if (record.code() == SHOW_FRAME) {
                if (frame == 0) {
                    place(body, shapeId, 2, 0, 0);
                    if (shapeId == RUNWAY_SHAPE) {
                        int depth = 3;
                        for (Facade facade : FACADES) {
                            for (int[] position : facade.positions()) {
                                place(body, facade.shapeId(), depth++, position[0] * 20, position[1] * 20);
                            }
                        }
                        // The long hangar sits in front of part of the left service block.
                        place(body, HANGAR_SHAPE, depth++, 0, 0);
                        place(body, HANGAR_SHAPE, depth++, HANGAR_REPEAT_X, 0);
                        for (Facade vehicle : VEHICLES) {
                            for (int[] position : vehicle.positions()) {
                                place(body, vehicle.shapeId(), depth++, position[0] * 20, position[1] * 20);
                            }
                        }
                    }
                } else if (frame == 1 && shapeId == GRASS_SHAPE) {
                    VectorAircraft.tag(body, REMOVE_OBJECT, new byte[]{2, 0});
                }
                frame++;
            }
            body.write(record.encoded());
        }
        if (frame != (shapeId == GRASS_SHAPE ? 3 : 1)) {
            throw new IOException("Unexpected airport sprite timeline: " + sprite.id());
        }
        return body.toByteArray();
    }

    public static void main(String[] args) throws IOException {
        var game = Path.of("reference/vector-aircraft.swf");
        var art = ImageIO.read(Path.of("assets/airport/runway-and-grass.png").toFile());
        if (art == null || art.getWidth() != 2172 || art.getHeight() != 724) {
            throw new IOException("Expected the 2172 × 724 runway and grass image");
        }
        var grass = texture(art, ASPHALT_BOTTOM, art.getHeight(), 1383, 558);
        var water = ImageIO.read(Path.of("assets/airport/river-water.jpg").toFile());
        if (water == null) throw new IOException("Missing river water texture");
        var dirt = ImageIO.read(Path.of("assets/airport/dirt-track.jpg").toFile());
        if (dirt == null) throw new IOException("Missing dirt track texture");
        var wheel = ImageIO.read(Path.of("assets/aircraft/landing-wheel.png").toFile());
        if (wheel == null) throw new IOException("Missing landing wheel image");
        var gear = landingGear(wheel);
        var looseWheel = texture(wheel, 0, wheel.getHeight(), 6 * GEAR_DENSITY, 6 * GEAR_DENSITY);
        var runway = texture(art, 0, ASPHALT_BOTTOM, art.getWidth(), 27);
        var hangarArt = ImageIO.read(Path.of("assets/airport/main-hangar.png").toFile());
        if (hangarArt == null) throw new IOException("Missing main hangar image");
        var visible = VectorAircraft.visibleBounds(hangarArt);
        var facade = hangarArt.getSubimage(visible.left(), visible.top(), visible.width(), visible.height());
        var hangar = texture(facade, 0, facade.getHeight(), 654, 195);
        var towerArt = ImageIO.read(Path.of("assets/airport/control-tower.png").toFile());
        if (towerArt == null) throw new IOException("Missing control tower image");
        // Preserve the shared tower sprite's padding and visible footprint.
        var towerSlot = new VectorAircraft.Slot(184, 264, new VectorAircraft.Bounds(25, 13, 141, 253));
        var tower = VectorAircraft.fitBitmap(towerArt, VectorAircraft.visibleBounds(towerArt), towerSlot, 3);
        var facadeAtlas = ImageIO.read(Path.of("assets/airport/service-buildings.png").toFile());
        if (facadeAtlas == null) throw new IOException("Missing airport service building images");
        var hills = scenery("distant-hills.png",
            new VectorAircraft.Slot(670, 105, new VectorAircraft.Bounds(0, 0, 670, 105)));
        blendTileEdges(hills);
        var cloud = scenery("cloud.png",
            new VectorAircraft.Slot(346, 156, new VectorAircraft.Bounds(34, 15, 311, 141)));
        var tree = scenery("foreground-tree.png",
            new VectorAircraft.Slot(99, 94, new VectorAircraft.Bounds(5, 5, 87, 84)));
        var pine = scenery("foreground-pine.png",
            new VectorAircraft.Slot(63, 127, new VectorAircraft.Bounds(9, 2, 55, 124)));
        var road = accessRoad(ImageIO.read(Path.of("reference/decompiled/images/541.png").toFile()), art);
        var vehicleSheet = ImageIO.read(Path.of("assets/airport/service-vehicles.png").toFile());
        if (vehicleSheet == null || vehicleSheet.getWidth() != 1024 || vehicleSheet.getHeight() != 256) {
            throw new IOException("Expected a 1024 × 256 airport vehicle sheet");
        }
        var vehicleCells = new ArrayList<BufferedImage>();
        for (int i = 0; i < VEHICLES.size(); i++) {
            var cell = vehicleSheet.getSubimage(i * 256, 0, 256, 256);
            var bounds = VectorAircraft.visibleBounds(cell);
            vehicleCells.add(cell.getSubimage(bounds.left(), bounds.top(), bounds.width(), bounds.height()));
        }
        var stairArt = vehicleCells.getLast();
        var stairs = VectorAircraft.fitBitmap(stairArt, VectorAircraft.visibleBounds(stairArt),
            new VectorAircraft.Slot(35, 40, new VectorAircraft.Bounds(11, 7, 28, 38)), BACKGROUND_DENSITY);
        var airportStrip = cleanAirportStrip();
        var sceneryBitmaps = Map.of(HILLS_BITMAP, hills, CLOUD_BITMAP, cloud, TREE_BITMAP, tree,
            PINE_BITMAP, pine, ACCESS_ROAD_BITMAP, road, STAIRS_BITMAP, stairs);
        byte[] source = decompress(Files.readAllBytes(Path.of("reference/game.swf")));
        var backgrounds = new HashMap<Integer, Tag>();
        var terrain = new HashMap<Integer, Tag>();
        Tag originalGearShape = null;
        for (Tag record : readTags(source, VectorAircraft.rectLength(source[0]) + 4)) {
            if ((record.code() == 2 || record.code() == 22) && BACKGROUND_FILLS.containsKey(record.id())) {
                backgrounds.put(record.id(), record);
            }
            if (record.code() == 2 && TERRAIN_SHAPES.contains(record.id())) {
                terrain.put(record.id(), record);
            }
            if (record.code() == 2 && record.id() == GEAR_SHAPE) originalGearShape = record;
        }
        if (backgrounds.size() != BACKGROUND_FILLS.size()) throw new IOException("Missing original scenery shapes");
        if (originalGearShape == null) throw new IOException("Missing original landing gear shape");
        byte[] file = Files.readAllBytes(game);
        byte[] original = decompress(file);
        int offset = VectorAircraft.rectLength(original[0]) + 4;
        var movie = new ByteArrayOutputStream();
        movie.write(original, 0, offset);
        int installed = 0;
        int towerEdits = 0;
        int sceneryEdits = 0;
        int terrainEdits = 0;
        int gearEdits = 0;
        boolean installedStrip = false;
        for (Tag record : readTags(original, offset)) {
            int id = record.id();
            if (record.code() == 36 && id == WHEEL_BITMAP) continue;
            if ((record.code() == 2 || record.code() == 32) && id == WHEEL_SHAPE) {
                putTexture(movie, WHEEL_SHAPE, WHEEL_BITMAP, looseWheel, VectorAircraft.shapeBounds(record.body()));
                gearEdits++;
                continue;
            }
            if (record.code() == 36 && id == GEAR_BITMAP) {
                VectorAircraft.bitmapTag(movie, GEAR_BITMAP, gear);
                gearEdits++;
                continue;
            }
            if (record.code() == 2 && id == GEAR_SHAPE) {
                VectorAircraft.tag(movie, 2, landingGearShape(originalGearShape));
                gearEdits++;
                continue;
            }
            if (record.code() == 36 && id >= FIRST_TERRAIN_BITMAP
                    && id < FIRST_TERRAIN_BITMAP + TERRAIN_SHAPES.size()) continue;
            if (record.code() == 2 && terrain.containsKey(id)) {
                putTerrain(movie, terrain.get(id), TERRAIN_SHAPES.indexOf(id), dirt, water);
                terrainEdits++;
                continue;
            }
            if ((record.code() == 35 || record.code() == 36) && id == AIRPORT_STRIP_BITMAP) {
                VectorAircraft.bitmapTag(movie, id, airportStrip);
                installedStrip = true;
                continue;
            }
            if ((record.code() == 35 || record.code() == 36) && sceneryBitmaps.containsKey(id)) {
                VectorAircraft.bitmapTag(movie, id, sceneryBitmaps.get(id));
                sceneryEdits++;
                continue;
            }
            if (backgrounds.containsKey(id) && record.code() == backgrounds.get(id).code()) {
                VectorAircraft.tag(movie, record.code(), backgroundShape(backgrounds.get(id), sceneryBitmaps));
                sceneryEdits++;
                continue;
            }
            if (record.code() == 36 && id == TOWER_BITMAP) {
                VectorAircraft.bitmapTag(movie, id, tower);
                towerEdits++;
                continue;
            }
            if ((record.code() == 2 || record.code() == 32) && id == TOWER_SHAPE) {
                putTextureShape(movie, id, TOWER_BITMAP, tower, new VectorAircraft.Bounds(0, 0, 3680, 5280));
                towerEdits++;
                continue;
            }
            if ((record.code() == 2 || record.code() == 32 || record.code() == 36)
                && id >= GRASS_SHAPE && id < FIRST_VEHICLE_BITMAP + VEHICLES.size()) continue;
            if (record.code() != 39 || (id != 536 && id != 539 && id != 540)) {
                movie.write(record.encoded());
                continue;
            }
            if (id == 536) {
                // Match the outline of ground shape 533 exactly, in twips.
                putTexture(movie, GRASS_SHAPE, GRASS_BITMAP, grass,
                    new VectorAircraft.Bounds(-8969, 172, 9471, 7613));
            } else if (id == 539) {
                // Stay inside the original pavement's opaque area and beveled ends.
                putTexture(movie, RUNWAY_SHAPE, RUNWAY_BITMAP, runway,
                    new VectorAircraft.Bounds(280, 4440, 43320, 4620));
                // Cover the original glazed frontage up to the pavement and adjacent annex.
                putTexture(movie, HANGAR_SHAPE, HANGAR_BITMAP, hangar,
                    new VectorAircraft.Bounds(3780, 3100, 8140, 4400));
                for (int i = 0; i < FACADES.size(); i++) {
                    Facade facadeSlot = FACADES.get(i);
                    int left = facadeAtlas.getWidth() * i / FACADES.size();
                    int right = facadeAtlas.getWidth() * (i + 1) / FACADES.size();
                    var cell = facadeAtlas.getSubimage(left, 0, right - left, facadeAtlas.getHeight());
                    var crop = VectorAircraft.visibleBounds(cell);
                    var artSlot = new VectorAircraft.Slot(facadeSlot.width(), facadeSlot.height(),
                        new VectorAircraft.Bounds(0, 0, facadeSlot.width(), facadeSlot.height()));
                    putTexture(movie, facadeSlot.shapeId(), FIRST_FACADE_BITMAP + i,
                        VectorAircraft.fitBitmap(cell, crop, artSlot, 3),
                        new VectorAircraft.Bounds(0, 0, facadeSlot.width() * 20, facadeSlot.height() * 20));
                }
                for (int i = 0; i < VEHICLES.size(); i++) {
                    Facade vehicle = VEHICLES.get(i);
                    var cell = vehicleCells.get(i);
                    putTexture(movie, vehicle.shapeId(), FIRST_VEHICLE_BITMAP + i,
                        texture(cell, 0, cell.getHeight(), vehicle.width() * 3, vehicle.height() * 3),
                        new VectorAircraft.Bounds(0, 0, vehicle.width() * 20, vehicle.height() * 20));
                }
            }
            VectorAircraft.tag(movie, 39, putOverlay(record, id == 536 ? GRASS_SHAPE : RUNWAY_SHAPE));
            installed++;
        }
        if (installed != 3 || !installedStrip) throw new IOException("Missing airport strip or ground sprite");
        if (towerEdits != 2) throw new IOException("Missing control tower definitions");
        if (terrainEdits != TERRAIN_SHAPES.size()) throw new IOException("Missing curved terrain definitions");
        if (gearEdits != 3) throw new IOException("Missing landing gear definitions");
        if (sceneryEdits != sceneryBitmaps.size() + BACKGROUND_FILLS.size()) {
            throw new IOException("Missing scenery definitions");
        }

        var rebuilt = new ByteArrayOutputStream();
        rebuilt.write(file, 0, 4);
        VectorAircraft.little(rebuilt, movie.size() + 8, 4);
        try (var compressed = new DeflaterOutputStream(rebuilt)) {
            movie.writeTo(compressed);
        }
        var pending = Files.createTempFile(game.getParent(), "airport-", ".tmp");
        try {
            Files.write(pending, rebuilt.toByteArray());
            Files.move(pending, game, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending);
        }
        System.out.println("Installed the remastered airport art in the playable build.");
    }
}
