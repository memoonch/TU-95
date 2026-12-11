import java.io.ByteArrayOutputStream;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.zip.DeflaterOutputStream;
import javax.imageio.ImageIO;

class InstallOriginalHud {
    private static final Set<Integer> DISTANT_SCENERY = Set.of(82, 236, 557);
    private static final int TITLE_BACKGROUND = 273;
    private static final int PAUSE_MENU = 822;
    private static final int PAUSE_SHADE = 3178;
    private static final int PAUSE_SHADE_BITMAP = 3179;
    private static final Set<Integer> PAUSE_CONTENT = Set.of(799, 281, 441, 814, 817, 818, 821);
    private static final int TITLE_BITMAP = 2968;
    private static final Set<Integer> EMBED_BUTTONS = Set.of(17, 437, 516, 810);
    private static final int GAMES_BUTTON = 441;
    private static final int PAUSE_GAMES_BUTTON = 807;
    private static final int GAMES_BUTTON_ART_SOURCE = 437;
    private static final int MAIN_MENU_FRAME = 5;
    private static final int CAMPAIGN_ENDING_FRAME = 31;
    private static final String OTHER_GAMES_URL =
        "https://www.freeonlinegames.com/?utm_source=games&utm_medium=TU96";
    private static final int FLAP_DEMO_AIRCRAFT = 505;
    private static final int GOLD_MEDAL_SHAPE = 1114;
    private static final int SILVER_MEDAL_SHAPE = 1118;
    private static final int BRONZE_MEDAL_SHAPE = 1122;
    private static final Set<Integer> ORIGINAL_MEDAL_BITMAPS = Set.of(1113, 1117, 1121);
    private static final int REFUELING_AIRPORT_X = 150_000;
    // The fighter moves during the rendezvous, so use a representative refueling
    // position to shorten the leg while keeping the runway fixed from mission start.
    private static final int REFUELING_REFERENCE_X = 15_000;
    private static final int REFUELING_AIRPORT_SHIFT =
        (REFUELING_AIRPORT_X - REFUELING_REFERENCE_X) * 15 / 100;

    private static void shiftRefuelingCoordinate(byte[] placement, int coordinate, int expected,
                                                  boolean airportLoad) throws IOException {
        var push = new ByteArrayOutputStream();
        if (airportLoad) AirportDistanceHud.push(push, "_x", coordinate);
        else AirportDistanceHud.push(push, coordinate);
        byte[] original = push.toByteArray();
        int shifted = coordinate - REFUELING_AIRPORT_SHIFT;
        int matches = 0;
        // Replace complete integer Push records with the same byte length so AVM1
        // branches and clip-action lengths keep their original offsets.
        for (int offset = 0; offset <= placement.length - original.length; offset++) {
            int end = offset + original.length;
            if (!Arrays.equals(placement, offset, end, original, 0, original.length)) continue;
            for (int i = 0; i < 4; i++) placement[end - 4 + i] = (byte) (shifted >>> (8 * i));
            matches++;
        }
        if (matches != expected) throw new IOException("Unexpected Level 2 coordinate count for " + coordinate);
    }

    private static InstallAirportImage.Tag moveRefuelingAirport(InstallAirportImage.Tag tag, boolean airport)
            throws IOException {
        byte[] placement = tag.body().clone();
        shiftRefuelingCoordinate(placement, REFUELING_AIRPORT_X, airport ? 1 : 3, airport);
        if (!airport) {
            shiftRefuelingCoordinate(placement, 158_000, 3, false); // End of landing check.
            shiftRefuelingCoordinate(placement, 130_000, 1, false); // Start of approach prompt.
            shiftRefuelingCoordinate(placement, 131_000, 1, false); // End of approach prompt.
        }
        var encoded = new ByteArrayOutputStream();
        VectorAircraft.tag(encoded, tag.code(), placement);
        return new InstallAirportImage.Tag(tag.code(), tag.id(), placement, encoded.toByteArray());
    }

    private static byte[] lowerOtherGamesButton(byte[] original) throws IOException {
        byte[] placement = original.clone();
        int bit = 6 * 8; // Matrix begins after PlaceObject3 flags, depth, and character ID.
        for (int field = 0; field < 2; field++) {
            if (VectorAircraft.signedBits(placement, bit++, 1) != 0) {
                bit += 5 + 2 * (VectorAircraft.signedBits(placement, bit, 5) & 31);
            }
        }
        int width = VectorAircraft.signedBits(placement, bit, 5) & 31;
        int y = bit + 5 + width;
        int lowered = VectorAircraft.signedBits(placement, y, width) + 34 * 20;
        if (width == 0 || lowered >= 1 << (width - 1)) {
            throw new IOException("Unexpected main menu button translation");
        }
        VectorAircraft.setBits(placement, y, width, lowered);
        return placement;
    }

    private static byte[] fitEndingGamesButton(byte[] placement) throws IOException {
        int matrixStart = 6; // PlaceObject3 flags, depth, and character ID.
        int bit = matrixStart * 8;
        if (VectorAircraft.signedBits(placement, bit, 2) != 0) {
            throw new IOException("Unexpected campaign button scale or rotation");
        }
        int width = VectorAircraft.signedBits(placement, bit + 2, 5) & 31;
        int matrixEnd = matrixStart + (7 + 2 * width + 7) / 8;
        var matrix = new VectorAircraft.Bits();
        int scale = Math.round(.66f * 65536);
        matrix.put(1, 1);
        matrix.put(17, 5);
        matrix.put(scale, 17);
        matrix.put(scale, 17);
        matrix.put(0, 1);
        matrix.put(15, 5);
        matrix.put(12 * 20, 15);
        matrix.put(425 * 20, 15);

        var result = new ByteArrayOutputStream();
        result.write(placement, 0, matrixStart);
        result.write(matrix.finish());
        result.write(placement, matrixEnd, placement.length - matrixEnd);
        return result.toByteArray();
    }

    private static byte[] shrinkFlapExample(byte[] placement) throws IOException {
        int bit = 5 * 8;
        if (VectorAircraft.signedBits(placement, bit++, 1) == 0) throw new IOException("Missing demo scale");
        int width = VectorAircraft.signedBits(placement, bit, 5) & 31;
        bit += 5;
        int sx = VectorAircraft.signedBits(placement, bit, width);
        int sy = VectorAircraft.signedBits(placement, bit + width, width);
        bit += 2 * width;
        if (VectorAircraft.signedBits(placement, bit++, 1) == 0) throw new IOException("Missing demo rotation");
        width = VectorAircraft.signedBits(placement, bit, 5) & 31;
        bit += 5;
        int ry = VectorAircraft.signedBits(placement, bit, width);
        int rx = VectorAircraft.signedBits(placement, bit + width, width);
        bit += 2 * width;
        width = VectorAircraft.signedBits(placement, bit, 5) & 31;
        bit += 5;
        int x = VectorAircraft.signedBits(placement, bit, width);
        int y = VectorAircraft.signedBits(placement, bit + width, width);
        int end = (bit + 2 * width + 7) / 8;

        double scale = .72;
        int centerX = 113 * 20, centerY = 70 * 20;
        x += (int)Math.round((1 - scale) * (sx * centerX + rx * centerY) / 65536);
        y += (int)Math.round((1 - scale) * (ry * centerX + sy * centerY) / 65536);
        var matrix = new VectorAircraft.Bits();
        for (int[] pair : new int[][]{{sx, sy}, {ry, rx}}) {
            matrix.put(1, 1);
            matrix.put(18, 5);
            matrix.put((int)Math.round(pair[0] * scale), 18);
            matrix.put((int)Math.round(pair[1] * scale), 18);
        }
        matrix.put(16, 5);
        matrix.put(x, 16);
        matrix.put(y, 16);
        var result = new ByteArrayOutputStream();
        result.write(placement, 0, 5);
        result.write(matrix.finish());
        result.write(placement, end, placement.length - end);
        return result.toByteArray();
    }

    private static BufferedImage softenBackground(BufferedImage image, double sigma) {
        return softenBackground(image, sigma, false);
    }

    private static BufferedImage softenBackground(BufferedImage image, double sigma, boolean repeatingHills) {
        int radius = (int)Math.ceil(sigma * 3);
        float[] weights = new float[radius * 2 + 1];
        float sum = 0;
        for (int x = -radius; x <= radius; x++) {
            float weight = (float)Math.exp(-x * x / (2 * sigma * sigma));
            weights[x + radius] = weight;
            sum += weight;
        }
        for (int i = 0; i < weights.length; i++) weights[i] /= sum;
        var horizontal = new ConvolveOp(new Kernel(weights.length, 1, weights), ConvolveOp.EDGE_NO_OP, null);
        var vertical = new ConvolveOp(new Kernel(1, weights.length, weights), ConvolveOp.EDGE_NO_OP, null);
        if (!repeatingHills) return vertical.filter(horizontal.filter(image, null), null);

        // The scrolling tile repeats horizontally, opens onto sky above, and meets ground below.
        // Pad the kernel so it can sample across all three boundaries without leaving unblurred strips.
        int width = image.getWidth();
        int height = image.getHeight();
        var padded = new BufferedImage(width + 2 * radius, height + 2 * radius,
            BufferedImage.TYPE_INT_ARGB_PRE);
        for (int y = radius; y < padded.getHeight(); y++) {
            int sourceY = Math.min(y - radius, height - 1);
            for (int x = 0; x < padded.getWidth(); x++) {
                padded.setRGB(x, y, image.getRGB(Math.floorMod(x - radius, width), sourceY));
            }
        }
        var blurred = vertical.filter(horizontal.filter(padded, null), null)
            .getSubimage(radius, radius, width, height);
        for (int y = 0; y < radius; y++) {
            double t = y / (double)radius;
            double opacity = t * t * (3 - 2 * t);
            for (int x = 0; x < width; x++) {
                int pixel = blurred.getRGB(x, y);
                blurred.setRGB(x, y, ((int)Math.round((pixel >>> 24) * opacity) << 24) | (pixel & 0xffffff));
            }
        }
        return blurred;
    }

    private static boolean isEmbedButton(InstallAirportImage.Tag tag) {
        byte[] body = tag.body();
        return switch (tag.code()) {
            case 34 -> EMBED_BUTTONS.contains(tag.id());
            case 4 -> EMBED_BUTTONS.contains(VectorAircraft.u16(body, 0));
            case 26, 70 -> (body[0] & 2) != 0
                && EMBED_BUTTONS.contains(VectorAircraft.u16(body, tag.code() == 26 ? 3 : 4));
            default -> false;
        };
    }

    private static void writeWithoutEmbedButtons(ByteArrayOutputStream movie, InstallAirportImage.Tag tag)
            throws IOException {
        if (isEmbedButton(tag)) return;
        if (tag.code() != 39) {
            movie.write(tag.encoded());
            return;
        }
        var sprite = new ByteArrayOutputStream();
        sprite.write(tag.body(), 0, 4);
        for (var child : InstallAirportImage.readTags(tag.body(), 4)) {
            writeWithoutEmbedButtons(sprite, child);
        }
        if (sprite.size() == tag.body().length) {
            movie.write(tag.encoded());
        } else {
            VectorAircraft.tag(movie, 39, sprite.toByteArray());
        }
    }

    private static byte[] cleanPauseMenu(ByteArrayOutputStream movie, byte[] source) throws IOException {
        var shade = new BufferedImage(1344, 1100, BufferedImage.TYPE_INT_ARGB);
        var graphics = shade.createGraphics();
        try {
            graphics.scale(2, 2);
            graphics.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setColor(new java.awt.Color(8, 15, 22, 115));
            graphics.fillRect(0, 0, 672, 550);
            graphics.setColor(new java.awt.Color(9, 15, 21, 150));
            graphics.fillRoundRect(188, 74, 340, 385, 18, 18);
            graphics.setColor(java.awt.Color.WHITE);
            graphics.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 25));
            String heading = "PAUSED";
            graphics.drawString(heading, 358 - graphics.getFontMetrics().stringWidth(heading) / 2, 117);
        } finally {
            graphics.dispose();
        }
        InstallAirportImage.putTexture(movie, PAUSE_SHADE, PAUSE_SHADE_BITMAP, shade,
            new VectorAircraft.Bounds(0, 0, 672 * 20, 550 * 20));

        var timeline = new ByteArrayOutputStream();
        timeline.write(source, 0, 4);
        int frame = 1;
        for (var tag : InstallAirportImage.readTags(source, 4)) {
            byte[] body = tag.body();
            int code = tag.code();
            if (frame == 2 && (code == 26 || code == 70) && (body[0] & 2) != 0) {
                int id = VectorAircraft.u16(body, code == 26 ? 3 : 4);
                if (!PAUSE_CONTENT.contains(id)) continue;
            }
            if (code == 1 && frame++ == 2) {
                InstallAirportImage.place(timeline, PAUSE_SHADE, 33, -607 * 20, -10 * 20);
            }
            timeline.write(tag.encoded());
        }
        if (frame != 3) throw new IOException("Unexpected pause timeline");
        return timeline.toByteArray();
    }
    public static void main(String[] args) throws IOException {
        byte[] source = Files.readAllBytes(Path.of("reference/game.swf"));
        byte[] original = InstallAirportImage.decompress(source);
        int start = VectorAircraft.rectLength(original[0]) + 4;
        var tags = InstallAirportImage.readTags(original, start);
        var gamesArt = tags.stream()
            .filter(tag -> tag.code() == 34 && tag.id() == GAMES_BUTTON_ART_SOURCE)
            .findFirst().orElseThrow(() -> new IOException("Missing Play other games artwork")).body();
        var layout = new CockpitHudPolish(tags);
        var tutorial = new CockpitTutorial(tags, true);
        var aircraft = new OriginalSideArtwork(tags);
        var approvedRoll = new ApprovedRollArtwork(tags);
        var shortcuts = new MenuKeyboardShortcuts();
        var backdrop = new BackgroundTextureBudget();
        var friendlyFighter = new RefuelingArt.Fighter();
        var parkedVehicles = new InstallAirportImage.ParkedVehicles();
        var aircraftEffects = new InstallAirportImage.AircraftEffects();
        var countermeasures = new CountermeasureArt(tags);
        var storm = new StormArt(tags);
        var paratroopers = new ParatrooperArt(false);
        var missionPayload = new TargetAirfieldArt.MissionPayload();
        var wheel = ImageIO.read(Path.of("assets/aircraft/landing-wheel.png").toFile());
        if (wheel == null) throw new IOException("Missing landing wheel artwork");
        // Lower the visible tire tops while keeping the original runway contact line.
        var gear = InstallAirportImage.landingGear(wheel, 4, 5);
        int wheelSize = 6 * InstallAirportImage.GEAR_DENSITY;
        var looseWheel = InstallAirportImage.texture(wheel, 0, wheel.getHeight(), wheelSize, wheelSize);
        var hills = softenBackground(InstallAirportImage.distantHills(), 4.0, true);
        var backgrounds = Map.of(InstallAirportImage.HILLS_BITMAP, hills,
            InstallAirportImage.CLOUD_BITMAP, softenBackground(InstallAirportImage.distantCloud(), 2.0));
        var movie = new ByteArrayOutputStream();
        movie.write(original, 0, start);
        int gauges = 0;
        int radar = 0;
        int scenery = 0;
        int titles = 0;
        var title = ImageIO.read(Path.of("assets/title/original-menu-hd.png").toFile());
        if (title == null) throw new IOException("Unreadable title background");
        var medals = ImageIO.read(Path.of("assets/cockpit/campaign-medals.png").toFile());
        if (medals == null || medals.getWidth() != 900 || medals.getHeight() != 360) {
            throw new IOException("Expected three 300 × 360 campaign medals");
        }
        int medalEdits = 0;
        int endingGamesPlacements = 0;
        int gearEdits = 0;
        int frame = 1;
        int flapExamples = 0;
        int refuelingAirportEdits = 0;
        for (var tag : tags) {
            if (tag.code() == 34 && (tag.id() == GAMES_BUTTON || tag.id() == PAUSE_GAMES_BUTTON)) {
                byte[] button = tag.body().clone();
                int actions = 3 + VectorAircraft.u16(button, 3);
                if (tag.id() == GAMES_BUTTON) {
                    if (actions != 3 + VectorAircraft.u16(gamesArt, 3)) {
                        throw new IOException("Unexpected Play other games button record length");
                    }
                    System.arraycopy(gamesArt, 5, button, 5, actions - 5);
                }
                if (VectorAircraft.u16(button, actions) != 0
                        || VectorAircraft.u16(button, actions + 2) != 8
                        || (button[actions + 4] & 255) != 0x83) {
                    throw new IOException("Unexpected Play other games button action");
                }
                byte[] destination = (OTHER_GAMES_URL + "\0_blank\0").getBytes(StandardCharsets.US_ASCII);
                var linked = new ByteArrayOutputStream();
                linked.write(button, 0, actions + 5);
                VectorAircraft.little(linked, destination.length, 2);
                linked.write(destination);
                linked.write(0);
                VectorAircraft.tag(movie, 34, linked.toByteArray());
                continue;
            }
            if (parkedVehicles.install(movie, tag) || backdrop.install(movie, tag) || shortcuts.install(movie, tag) || friendlyFighter.install(movie, tag)
                    || aircraft.install(movie, tag) || approvedRoll.install(movie, tag)) continue;
            int code = tag.code();
            if (code == 35 && ORIGINAL_MEDAL_BITMAPS.contains(tag.id())) continue;
            int medalTier = code == 2 ? switch (tag.id()) {
                case GOLD_MEDAL_SHAPE -> 0;
                case SILVER_MEDAL_SHAPE -> 1;
                case BRONZE_MEDAL_SHAPE -> 2;
                default -> -1;
            } : -1;
            if (medalTier >= 0) {
                var image = medals.getSubimage(medalTier * 300 + 48, 0, 204, 360);
                var slot = VectorAircraft.shapeBounds(tag.body());
                // Keep the original vertical fit and compensate for the 960 × 540 stage stretch.
                int inset = 140;
                var fit = new VectorAircraft.Bounds(slot.left() + inset, slot.top(),
                    slot.right() - inset, slot.bottom());
                InstallAirportImage.putTexture(movie, tag.id(), tag.id() - 1, image, fit);
                medalEdits++;
                continue;
            }
            if ((frame == MAIN_MENU_FRAME || frame == CAMPAIGN_ENDING_FRAME)
                    && code == 70 && (tag.body()[0] & 6) == 6
                    && VectorAircraft.u16(tag.body(), 4) == GAMES_BUTTON) {
                byte[] placement = frame == MAIN_MENU_FRAME ? lowerOtherGamesButton(tag.body())
                    : fitEndingGamesButton(tag.body());
                if (frame == CAMPAIGN_ENDING_FRAME) endingGamesPlacements++;
                VectorAircraft.tag(movie, code, placement);
                continue;
            }
            if (RefuelingDirectionHud.installMissionGuidance(movie, tag, frame)) continue;
            if (code == 1) {
                if (frame == MAIN_MENU_FRAME) {
                    MainMenuVersion.write(movie);
                    MainMenuVersion.place(movie);
                }
                if (frame == MAIN_MENU_FRAME + 1) MainMenuVersion.remove(movie);
                frame++;
            }
            if (frame == RefuelingDirectionHud.REFUELING_FRAME && (code == 26 || code == 70)
                    && (tag.body()[0] & 2) != 0) {
                int child = VectorAircraft.u16(tag.body(), code == 26 ? 3 : 4);
                if ((code == 26 && child == 539) || (code == 70 && child == 1011)) {
                    tag = moveRefuelingAirport(tag, child == 539);
                    refuelingAirportEdits++;
                }
            }
            if (InstallAirportImage.putTerrainBehindRunways(movie, tag, frame)) continue;
            if (frame == 7 && code == 26 && (tag.body()[0] & 6) == 6
                    && VectorAircraft.u16(tag.body(), 3) == FLAP_DEMO_AIRCRAFT) {
                VectorAircraft.tag(movie, code, shrinkFlapExample(tag.body()));
                flapExamples++;
                continue;
            }
            if (code == 2 && tag.id() == InstallAirportImage.WHEEL_SHAPE) {
                InstallAirportImage.putTexture(movie, tag.id(), InstallAirportImage.WHEEL_BITMAP, looseWheel,
                    VectorAircraft.shapeBounds(tag.body()));
                gearEdits++;
                continue;
            }
            if (code == 36 && tag.id() == InstallAirportImage.GEAR_BITMAP) {
                VectorAircraft.bitmapTag(movie, tag.id(), gear);
                gearEdits++;
                continue;
            }
            if (code == 2 && tag.id() == InstallAirportImage.GEAR_SHAPE) {
                VectorAircraft.tag(movie, code, InstallAirportImage.landingGearShape(tag));
                gearEdits++;
                continue;
            }
            if (code == 2 && tag.id() == TITLE_BACKGROUND) {

                VectorAircraft.jpegAlphaBitmapTag(movie, TITLE_BITMAP, title, .96f);
                InstallAirportImage.putTextureShape(movie, TITLE_BACKGROUND, TITLE_BITMAP, title,
                    new VectorAircraft.Bounds(0, 0, 670 * 20, 450 * 20));
                titles++;
                continue;
            }
            if (code == 39 && tag.id() == PAUSE_MENU) {
                byte[] pause = cleanPauseMenu(movie, tag.body());
                VectorAircraft.tag(movie, 39, pause);
                continue;
            }
            var background = backgrounds.get(tag.id());
            if ((code == 35 || code == 36) && background != null) {
                VectorAircraft.bitmapTag(movie, tag.id(), background);
                scenery++;
                continue;
            }
            if ((code == 2 || code == 22) && DISTANT_SCENERY.contains(tag.id())) {
                VectorAircraft.tag(movie, code, InstallAirportImage.backgroundShape(tag, backgrounds));
                scenery++;
                continue;
            }
            if (countermeasures.install(movie, tag, frame) || aircraftEffects.install(movie, tag)
                    || storm.install(movie, tag, true) || paratroopers.install(movie, tag)
                    || missionPayload.install(movie, tag)) continue;

            if (code == 35 && tag.id() == 899) {
                VectorAircraft.bitmapTag(movie, tag.id(), RefuelingArt.tutorialCard());
                continue;
            }
            if (layout.installGameplayHud(movie, tag, false) || tutorial.install(movie, tag)
                    || CockpitFlaps.install(movie, tag) || CockpitFlaps.installTakeOffDemo(movie, tag)) continue;
            if (CockpitGauges.install(movie, tag)) {
                gauges++;
            } else if (CockpitRadar.install(movie, tag)) {
                radar++;
            } else {
                writeWithoutEmbedButtons(movie, tag);
            }
        }
        layout.verifyGameplayHud(false);
        tutorial.verify();
        aircraft.verify();
        approvedRoll.verify();
        shortcuts.verify();
        backdrop.verify();
        friendlyFighter.verify();
        parkedVehicles.verify();
        aircraftEffects.verify();
        countermeasures.verify();
        storm.verify(true);
        paratroopers.verify();
        missionPayload.verify();
        if (flapExamples != 3) throw new IOException("Missing controls-page aircraft examples");
        if (gearEdits != 3) throw new IOException("Missing original landing gear definitions");
        if (gauges != 13 || radar != 8) throw new IOException("Missing original instrument definitions");
        if (scenery != 5) throw new IOException("Missing original background definitions");
        if (titles != 1) throw new IOException("Missing shared title background");
        if (medalEdits != 3) throw new IOException("Missing original medal definitions");
        if (endingGamesPlacements != 1) throw new IOException("Missing campaign Play Other Games button");
        if (refuelingAirportEdits != 2) throw new IOException("Missing Level 2 airport or landing checks");

        var swf = new ByteArrayOutputStream();
        swf.write(source, 0, 4);
        VectorAircraft.little(swf, movie.size() + 8, 4);
        try (var compressed = new DeflaterOutputStream(swf)) {
            movie.writeTo(compressed);
        }
        Files.write(Path.of("reference/original-with-hud.swf"), swf.toByteArray());
    }
}
