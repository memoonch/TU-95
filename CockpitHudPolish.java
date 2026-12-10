import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.geom.CubicCurve2D;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;

final class CockpitHudPolish {
    private static final int MENU_UP = 795;
    private static final int MENU_ACTIVE = 796;
    private static final int MENU_HIT = 797;
    private static final int MENU_BITMAP = 2528;
    private static final int MENU_ACTIVE_BITMAP = 2529;
    private static final int PAUSE_HEADER = 802;
    private static final int PAUSE_BACKDROP = 808;
    private static final int RESTART_UP = 811;
    private static final int RESUME_UP = 815;
    private static final int MAIN_MENU_UP = 819;
    private static final int RESTART_BUTTON = 814;
    private static final int RESUME_BUTTON = 817;
    private static final int MAIN_MENU_BUTTON = 821;
    private static final int PAUSE_SPRITE = 822;
    private static final int FIRST_PAUSE_BITMAP = 2530;
    private static final int RESULTS_BACKDROP = 2538;
    private static final int FIRST_RESULTS_BITMAP = 2539;
    private static final int PILOT_DIED = 509;
    private static final int RESULTS_MENU_UP = 510;
    private static final int RESULTS_MENU_BUTTON = 512;
    private static final int RETRY_UP = 513;
    private static final int RETRY_BUTTON = 515;
    private static final int MISSION_FAILED = 517;
    private static final int PILOT_DIED_FRAME = 10;
    private static final int MISSION_FAILED_FRAME = 11;
    private static final int RESULTS_ACTION_LEFT = 244;
    private static final int RESULTS_HEADING_WIDTH = 204;
    private static final Font RESULTS_FONT = new Font("Bahnschrift", Font.BOLD, 20);
    private static final int CAMPAIGN_END_FRAME = 31;
    private static final int CAMPAIGN_TITLE = 1109;
    private static final int MEDAL_CAPTION = 1110;
    private static final int CAMPAIGN_MENU_BUTTON = 1111;
    private static final int MEDAL_DISPLAY = 1124;
    private static final int ORIGINAL_CONTINUE_BUTTON = 498;
    private static final int CAMPAIGN_BACKDROP = 2546;
    private static final int CONTINUE_BUTTON = 2547;
    private static final int CONTINUE_UP = 2548;
    private static final int CAMPAIGN_MENU_UP = 2550;
    private static final int FIRST_SUCCESS_BITMAP = 2552;
    private static final int FIRST_MEDAL_ART = 2903;
    private static final int FIRST_MEDAL_BITMAP = 2906;
    private static final int MEDAL_CARD_WIDTH = 280;
    private static final int MEDAL_CARD_HEIGHT = 142;
    private static final int TITLE_FRAME = 5;
    private static final int TITLE_ART = 2559;
    private static final int TITLE_START_UP = 2560;
    private static final int TITLE_GAMES_UP = 2564;
    private static final int TITLE_START_BUTTON = 2566;
    private static final int TITLE_EMBED_BUTTON = 2567;
    private static final int TITLE_GAMES_BUTTON = 2568;
    private static final int TITLE_BITMAP = 2569;
    private static final int CONTROLS_FRAME = 7;
    private static final int CONTROLS_ART = 2576;
    private static final int CONTROLS_BITMAP = 2577;
    private static final int FIRST_BRIEFING_ART = 2580;
    private static final int FIRST_BRIEFING_BITMAP = 2586;
    private static final int SKIP_UP = 2592;
    private static final int SKIP_BUTTON = 2594;
    private static final int SKIP_BITMAP = 2595;
    private static final List<String> MISSION_OBJECTIVES = List.of(
        "Fly to the next airport", "Refuel the friendly aircraft", "Fly carefully in bad weather",
        "Dodge three missiles", "Drop paratroopers", "Drop a bomb");
    private static final List<String> ROUTE_LABELS = List.of(
        "", "REFUEL", "BAD WEATHER", "MISSILES", "DROP ZONE", "TARGET");
    private static final int TITLE_CONTENT_LEFT = 42;
    private static final int PAUSE_LEFT = -607;
    private static final int PAUSE_TOP = -10;
    private static final int PANEL_LEFT = -379;
    private static final int PANEL_TOP = 110;
    private static final int PANEL_WIDTH = 216;
    private static final int PANEL_HEIGHT = 308;
    private static final int ACTION_LEFT = -362;
    private static final int ACTION_WIDTH = 182;
    private static final int ACTION_HEIGHT = 44;
    private static final int PLAYER_RADAR_MARKER = 210;
    private static final int INSTRUMENT_PANEL = 233;
    private static final int FLAP_SPRITE = 175;
    private static final int BUTTON_WIDTH = 74;
    private static final int BUTTON_HEIGHT = 24;
    private static final int DENSITY = 3;
    private static final VectorAircraft.Bounds MENU_BOUNDS = new VectorAircraft.Bounds(28 * 20, 28 * 20,
        (28 + BUTTON_WIDTH) * 20, (28 + BUTTON_HEIGHT) * 20);
    // The existing button applies a two-pixel translation to the visible artwork.
    private static final VectorAircraft.Bounds MENU_HIT_BOUNDS = new VectorAircraft.Bounds(30 * 20, 30 * 20,
        (30 + BUTTON_WIDTH) * 20, (30 + BUTTON_HEIGHT) * 20);

    private final BufferedImage up = menu(false);
    private final BufferedImage active = menu(true);
    private final BufferedImage pausePanel = readPauseImage("pause-panel.png");
    private final BufferedImage pauseAirfield = readPauseImage("pause-airfield.jpg");
    private final BufferedImage pauseResume = readPauseImage("pause-resume.png");
    private final BufferedImage pauseSecondary = readPauseImage("pause-button.png");
    private int updated;
    private int pauseUpdated;
    private int resultsArtwork;
    private int resultsFrames;
    private int successFrames;
    private int titlePlacements;
    private int titleButtons;
    private int controlsPlacements;
    private int briefingPlacements;

    private final InstallAirportImage.Tag resultsTransition;

    CockpitHudPolish(List<InstallAirportImage.Tag> sourceTags) throws IOException {
        int frame = 1;
        for (var record : sourceTags) {
            if (record.code() == 1) frame++;
            if (frame > PILOT_DIED_FRAME) break;
            byte[] body = record.body();
            if (frame == PILOT_DIED_FRAME && record.code() == 70 && body.length >= 6
                    && (body[0] & 0x22) == 0x22 && VectorAircraft.u16(body, 2) == 30
                    && VectorAircraft.u16(body, 4) == 489) {
                resultsTransition = record;
                return;
            }
        }
        throw new IOException("Missing the original results transition clip");
    }

    private static BufferedImage readPauseImage(String name) throws IOException {
        var image = ImageIO.read(Path.of("assets/cockpit", name).toFile());
        if (image == null) throw new IOException("Unreadable pause menu image " + name);
        return image;
    }

    private static VectorAircraft.Bounds pauseBounds(int id) {
        if (id == TITLE_START_UP || id == TITLE_START_UP + 1) {
            return new VectorAircraft.Bounds(0, 0, 139 * 20, 43 * 20);
        }
        if (id == TITLE_GAMES_UP || id == TITLE_GAMES_UP + 1) {
            return new VectorAircraft.Bounds(0, 0, 139 * 20, 35 * 20);
        }
        if (id == PILOT_DIED || id == MISSION_FAILED) {
            return new VectorAircraft.Bounds(0, 0, RESULTS_HEADING_WIDTH * 20, 60 * 20);
        }
        int width = id == PAUSE_BACKDROP ? 672
            : id == RESULTS_BACKDROP || id == CAMPAIGN_BACKDROP ? 670
            : id == CAMPAIGN_TITLE || id == MEDAL_CAPTION ? 320 : ACTION_WIDTH;
        int height = id == PAUSE_BACKDROP ? 540
            : id == RESULTS_BACKDROP || id == CAMPAIGN_BACKDROP ? 450 : ACTION_HEIGHT;
        return new VectorAircraft.Bounds(0, 0, width * 20, height * 20);
    }

    private BufferedImage pauseArt(int id, VectorAircraft.Bounds area) {
        int width = (int) Math.ceil((area.right() - area.left()) / 20.0);
        int height = (int) Math.ceil((area.bottom() - area.top()) / 20.0);
        boolean backdrop = id == PAUSE_BACKDROP || id == RESULTS_BACKDROP || id == CAMPAIGN_BACKDROP;
        int density = backdrop ? 2 : DENSITY;
        var image = new BufferedImage(width * density, height * density, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.scale(density, density);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            if (id >= TITLE_START_UP && id <= TITLE_GAMES_UP + 1) {
                boolean start = id <= TITLE_START_UP + 1;
                boolean hover = (id & 1) == 1;
                String label = start ? "START" : "PLAY OTHER GAMES";
                var button = new RoundRectangle2D.Double(0.5, 0.5, width - 1, height - 1, 10, 10);
                if (start) {
                    graphics.setPaint(new GradientPaint(0, 0, hover ? new Color(255, 225, 168) : new Color(244, 207, 143),
                        0, height, hover ? new Color(239, 192, 115) : new Color(212, 161, 87)));
                    graphics.fill(button);
                    graphics.setColor(new Color(249, 217, 165));
                    graphics.draw(button);
                    graphics.setColor(new Color(21, 26, 28));
                } else {
                    graphics.setColor(hover ? new Color(37, 53, 62) : new Color(14, 29, 39));
                    graphics.fill(button);
                    graphics.setColor(hover ? new Color(202, 164, 103) : new Color(101, 122, 133));
                    graphics.draw(button);
                    graphics.setColor(new Color(220, 229, 229));
                }
                graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, start ? 16 : 11));
                var metrics = graphics.getFontMetrics();
                int baseline = (height + metrics.getAscent() - metrics.getDescent()) / 2;
                int textX = (width - metrics.stringWidth(label) + (start ? 18 : 0)) / 2;
                graphics.drawString(label, textX, baseline);
                if (start) {
                    int centerY = height / 2;
                    graphics.fillPolygon(new int[]{textX - 17, textX - 17, textX - 7},
                        new int[]{centerY - 6, centerY + 6, centerY}, 3);
                }
                return image;
            }
            if (backdrop) {
                // The legacy pause timeline covers an empty stage, so it needs an opaque scene.
                graphics.drawImage(pauseAirfield, 0, 0, width, height, null);
                graphics.setColor(new Color(9, 19, 21, 34));
                graphics.fillRect(0, 0, width, height);
                int x = id == CAMPAIGN_BACKDROP ? 155 : id == RESULTS_BACKDROP ? 227 : PANEL_LEFT - PAUSE_LEFT;
                int y = id == CAMPAIGN_BACKDROP ? 50 : id == RESULTS_BACKDROP ? 107 : PANEL_TOP - PAUSE_TOP;
                int panelWidth = id == CAMPAIGN_BACKDROP ? 360 : PANEL_WIDTH;
                int panelHeight = id == CAMPAIGN_BACKDROP ? 350 : id == RESULTS_BACKDROP ? 236 : PANEL_HEIGHT;
                graphics.setColor(new Color(7, 15, 17, 140));
                graphics.fillRoundRect(x + 2, y + 4, panelWidth, panelHeight, 13, 13);
                graphics.drawImage(pausePanel, x, y, panelWidth, panelHeight, null);
                return image;
            }

            if (id == PILOT_DIED || id == MISSION_FAILED) {
                graphics.setFont(RESULTS_FONT.deriveFont(22f));
                graphics.setColor(new Color(251, 240, 218));
                var outcome = "MISSION FAILED";
                graphics.drawString(outcome, (width - graphics.getFontMetrics().stringWidth(outcome)) / 2f,
                    id == PILOT_DIED ? 28 : 38);
                if (id == PILOT_DIED) {
                    graphics.setFont(RESULTS_FONT.deriveFont(Font.PLAIN, 14f));
                    graphics.setColor(new Color(200, 215, 212));
                    var reason = "The pilot died";
                    graphics.drawString(reason, (width - graphics.getFontMetrics().stringWidth(reason)) / 2f, 49);
                }
                return image;
            }

            boolean header = id == PAUSE_HEADER || id == CAMPAIGN_TITLE || id == MEDAL_CAPTION;
            boolean retry = id == RETRY_UP || id == RETRY_UP + 1;
            boolean resultsMenu = id == RESULTS_MENU_UP || id == RESULTS_MENU_UP + 1;
            boolean primary = id == RESUME_UP || id == RESUME_UP + 1 || retry
                || id == CONTINUE_UP || id == CONTINUE_UP + 1 || id == CAMPAIGN_MENU_UP || id == CAMPAIGN_MENU_UP + 1;
            boolean active = id == RESTART_UP + 1 || id == RESUME_UP + 1 || id == MAIN_MENU_UP + 1
                || id == RETRY_UP + 1 || id == RESULTS_MENU_UP + 1 || id == CONTINUE_UP + 1 || id == CAMPAIGN_MENU_UP + 1
                || id == SKIP_UP + 1;
            String label = switch (id) {
                case PAUSE_HEADER -> "PAUSED";
                case RESTART_UP, RESTART_UP + 1 -> "RESTART MISSION";
                case RESUME_UP, RESUME_UP + 1 -> "RESUME";
                case MAIN_MENU_UP, MAIN_MENU_UP + 1 -> "MAIN MENU";
                case RETRY_UP, RETRY_UP + 1 -> "RETRY";
                case RESULTS_MENU_UP, RESULTS_MENU_UP + 1 -> "MAIN MENU";
                case CAMPAIGN_TITLE -> "CAMPAIGN COMPLETE";
                case MEDAL_CAPTION -> "Medal awarded";
                case CONTINUE_UP, CONTINUE_UP + 1 -> "CONTINUE";
                case SKIP_UP, SKIP_UP + 1 -> "SKIP LEVEL";
                case CAMPAIGN_MENU_UP, CAMPAIGN_MENU_UP + 1 -> "MAIN MENU";
                default -> throw new IllegalArgumentException("Unexpected pause artwork " + id);
            };
            if (!header) {
                graphics.drawImage(primary ? pauseResume : pauseSecondary, 0, 0, width, height, null);
                if (retry || active) {
                    graphics.setComposite(AlphaComposite.SrcAtop);
                    graphics.setColor(retry ? new Color(40, 22, 10, active ? 118 : 151)
                        : primary ? new Color(255, 237, 199, 47) : new Color(155, 214, 199, 51));
                    graphics.fillRect(0, 0, width, height);
                    graphics.setComposite(AlphaComposite.SrcOver);
                }
            }
            graphics.setFont(retry || resultsMenu ? RESULTS_FONT.deriveFont(16f)
                : new Font(Font.SANS_SERIF, Font.BOLD,
                    id == PAUSE_HEADER ? 25 : id == CAMPAIGN_TITLE ? 22 : 15));
            var metrics = graphics.getFontMetrics();
            graphics.setColor(retry ? new Color(255, 244, 218)
                : primary ? new Color(32, 31, 25) : new Color(234, 243, 237));
            graphics.drawString(label, (width - metrics.stringWidth(label)) / 2f,
                (height + metrics.getAscent() - metrics.getDescent()) / 2f);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static int pauseBitmap(int id) {
        return switch (id) {
            case PAUSE_HEADER -> FIRST_PAUSE_BITMAP;
            case PAUSE_BACKDROP -> FIRST_PAUSE_BITMAP + 1;
            case RESTART_UP, RESTART_UP + 1 -> FIRST_PAUSE_BITMAP + 2 + id - RESTART_UP;
            case RESUME_UP, RESUME_UP + 1 -> FIRST_PAUSE_BITMAP + 4 + id - RESUME_UP;
            case MAIN_MENU_UP, MAIN_MENU_UP + 1 -> FIRST_PAUSE_BITMAP + 6 + id - MAIN_MENU_UP;
            default -> 0;
        };
    }

    static boolean isPauseArtwork(int id) {
        return pauseBitmap(id) != 0;
    }

    private static int resultsBitmap(int id) {
        return switch (id) {
            case PILOT_DIED -> FIRST_RESULTS_BITMAP + 1;
            case MISSION_FAILED -> FIRST_RESULTS_BITMAP + 2;
            case RESULTS_MENU_UP, RESULTS_MENU_UP + 1 -> FIRST_RESULTS_BITMAP + 3 + id - RESULTS_MENU_UP;
            case RETRY_UP, RETRY_UP + 1 -> FIRST_RESULTS_BITMAP + 5 + id - RETRY_UP;
            default -> 0;
        };
    }

    private void writeSuccessArt(ByteArrayOutputStream movie, int id, int bitmap) throws IOException {
        var area = pauseBounds(id);
        InstallAirportImage.putTexture(movie, id, bitmap, pauseArt(id, area), area);
    }

    private static BufferedImage titleArt(BufferedImage source) {
        int width = source.getWidth();
        int height = source.getHeight();
        var art = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var graphics = art.createGraphics();
        try {
            var navy = new Color(8, 19, 29);
            graphics.setColor(navy);
            graphics.fillRect(0, 0, width, height);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, 290, 130, width + 15, 748, 0, 261, width, height, null);
            var clearNavy = new Color(8, 19, 29, 0);
            graphics.setPaint(new LinearGradientPaint(290, 0, 900, 0,
                new float[]{0, 0.32f, 1}, new Color[]{navy, new Color(8, 19, 29, 225), clearNavy}));
            graphics.fillRect(290, 130, 610, 618);
            graphics.setPaint(new GradientPaint(0, 130, navy, 0, 253, clearNavy));
            graphics.fillRect(290, 130, width - 290, 123);
            graphics.setPaint(new GradientPaint(0, 612, clearNavy, 0, 748, navy));
            graphics.fillRect(290, 612, width - 290, 136);
            int left = Math.round(TITLE_CONTENT_LEFT * width / 670f);
            graphics.drawImage(titleLogo(source), left - 5, 218, 495, 138, null);
        } finally {
            graphics.dispose();
        }
        return art;
    }

    private static BufferedImage titleLogo(BufferedImage source) {
        // Extract the gold artwork from the original title's blue sky.
        var crop = source.getSubimage(103, 84, 677, 183);
        var logo = new BufferedImage(crop.getWidth(), crop.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < logo.getHeight(); y++) {
            for (int x = 0; x < logo.getWidth(); x++) {
                // A warm sky fleck sits left of the T's lower edge in the source crop.
                if (x < 17 && y >= 166) continue;
                int pixel = crop.getRGB(x, y);
                int red = (pixel >>> 16) & 255;
                int blue = pixel & 255;
                int opacity = Math.clamp((red - blue - 7) * 255 / 25, 0, 255);
                logo.setRGB(x, y, (opacity << 24) | (pixel & 0xffffff));
            }
        }
        return logo;
    }

    private BufferedImage briefingPanel(int mission) {
        var image = new BufferedImage(1340, 900, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            graphics.scale(2, 2);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(pauseAirfield, 0, 0, 670, 450, null);
            graphics.setColor(new Color(5, 16, 23, 195));
            graphics.fillRect(0, 0, 670, 450);
            graphics.setColor(new Color(15, 32, 40, 248));
            graphics.fillRoundRect(32, 36, 606, 378, 16, 16);
            graphics.setColor(new Color(103, 129, 130));
            graphics.drawRoundRect(32, 36, 606, 378, 16, 16);

            String title = mission == 0 ? "Flight controls" : "Mission " + mission + " of " + MISSION_OBJECTIVES.size();
            controlsText(graphics, title, 56, 91, 32, new Color(244, 234, 210));
            graphics.setColor(new Color(74, 102, 107));
            graphics.drawLine(56, 110, 614, 110);
            graphics.drawLine(356, 136, 356, 324);
            graphics.drawLine(56, 337, 614, 337);

            if (mission != 0) {
                missionStep(graphics, "1", "Take off", 151);
                missionStep(graphics, "2", MISSION_OBJECTIVES.get(mission - 1), 207);
                missionStep(graphics, "3", "Land at the next airport", 263);
                drawMissionRoute(graphics, ROUTE_LABELS.get(mission - 1));
                return image;
            }
            controlRow(graphics, "↑", "Increase throttle", 144);
            controlRow(graphics, "←  →", "Pitch nose up or down", 188);
            controlRow(graphics, "G", "Toggle landing gear", 232);
            controlRow(graphics, "F", "Cycle flaps", 276);

            controlsText(graphics, "Flap settings", 381, 159, 18, new Color(244, 234, 210));
            flapRow(graphics, "TAKE OFF", "For takeoff", 195);
            flapRow(graphics, "NORMAL", "For flight", 239);
            flapRow(graphics, "LAND", "For landing", 283);

            controlsText(graphics, "Hold ↑ to build speed on the runway.", 56, 381, 14, new Color(210, 222, 220));
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static void missionStep(Graphics2D graphics, String number, String objective, int y) {
        graphics.setColor(new Color(43, 65, 66));
        graphics.fillOval(56, y, 28, 28);
        controlsText(graphics, number, 65, y + 20, 15, new Color(237, 190, 116));
        controlsText(graphics, objective, 97, y + 20, 15, new Color(227, 237, 235));
    }

    private static void drawMissionRoute(Graphics2D graphics, String checkpoint) {
        int left = 375;
        int right = 614;
        int top = 132;
        int bottom = 321;
        graphics.setPaint(new GradientPaint(left, top, new Color(27, 54, 68),
            right, bottom, new Color(17, 37, 51)));
        graphics.fillRoundRect(left, top, right - left, bottom - top, 10, 10);
        graphics.setColor(new Color(83, 124, 142, 70));
        for (int x = left + 16; x < right - 8; x += 16) graphics.drawLine(x, top + 8, x, bottom - 8);
        for (int y = top + 16; y < bottom - 8; y += 16) graphics.drawLine(left + 8, y, right - 8, y);
        var ink = new Color(211, 228, 231);
        var amber = new Color(237, 190, 116);
        graphics.setColor(new Color(100, 135, 147));
        graphics.drawRoundRect(left, top, right - left, bottom - top, 10, 10);
        controlsText(graphics, "FLIGHT PLAN", left + 13, top + 25, 12, ink);

        int runwayY = 280;
        int departure = 400;
        int arrival = 589;
        int center = (departure + arrival) / 2;
        graphics.setColor(ink);
        graphics.drawLine(departure - 12, runwayY, arrival + 12, runwayY);
        drawAirport(graphics, departure, runwayY);
        drawAirport(graphics, arrival, runwayY);
        var stroke = graphics.getStroke();
        graphics.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
            1, new float[]{5, 5}, 0));
        graphics.setColor(amber);
        graphics.draw(new CubicCurve2D.Double(departure + 10, runwayY - 2, 458, 197, 531, 197, arrival - 10, runwayY - 2));
        graphics.setStroke(stroke);
        if (!checkpoint.isEmpty()) {
            graphics.fillOval(center - 4, 213, 8, 8);
            graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
            int textWidth = graphics.getFontMetrics().stringWidth(checkpoint);
            graphics.drawString(checkpoint, center - textWidth / 2, 205);
        }
        controlsText(graphics, "TAKEOFF", departure - 13, 304, 10, ink);
        controlsText(graphics, "LANDING", arrival - 34, 304, 10, ink);
    }

    private static void drawAirport(Graphics2D graphics, int x, int runwayY) {
        graphics.drawRect(x - 4, runwayY - 15, 8, 15);
        graphics.drawRect(x - 7, runwayY - 20, 14, 5);
        graphics.drawLine(x, runwayY - 20, x, runwayY - 25);
    }

    private static void controlsText(Graphics2D graphics, String label, int x, int y, int size, Color color) {
        graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
        graphics.setColor(color);
        graphics.drawString(label, x, y);
    }

    private static void controlRow(Graphics2D graphics, String key, String action, int y) {
        graphics.setColor(new Color(39, 63, 69));
        graphics.fillRoundRect(56, y, 56, 31, 6, 6);
        graphics.setColor(new Color(127, 153, 152));
        graphics.drawRoundRect(56, y, 56, 31, 6, 6);
        graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
        graphics.setColor(new Color(245, 237, 214));
        graphics.drawString(key, 56 + (56 - graphics.getFontMetrics().stringWidth(key)) / 2, y + 22);
        controlsText(graphics, action, 125, y + 21, 16, new Color(227, 237, 235));
    }

    private static void flapRow(Graphics2D graphics, String mode, String action, int y) {
        controlsText(graphics, mode, 381, y, 12, new Color(237, 190, 116));
        controlsText(graphics, action, 470, y, 15, new Color(227, 237, 235));
    }

    boolean installControls(ByteArrayOutputStream movie, InstallAirportImage.Tag record, int frame) throws IOException {
        int code = record.code();
        int id = record.id();
        if ((code == 36 && id == CONTROLS_BITMAP) || (code == 32 && id == CONTROLS_ART)) return true;
        if (frame != CONTROLS_FRAME || (code != 26 && code != 70)) return false;
        byte[] body = record.body();
        if ((body[0] & 2) == 0) return false;
        int offset = code == 26 ? 1 : 2;
        int depth = VectorAircraft.u16(body, offset);
        int child = VectorAircraft.u16(body, offset + 2);
        switch (child) {
            case 273, CONTROLS_ART -> {
                InstallAirportImage.putTexture(movie, CONTROLS_ART, CONTROLS_BITMAP, briefingPanel(0),
                    new VectorAircraft.Bounds(0, 0, 670 * 20, 450 * 20));
                InstallAirportImage.place(movie, CONTROLS_ART, depth, 0, 0);
            }
            case ORIGINAL_CONTINUE_BUTTON, CONTINUE_BUTTON ->
                InstallAirportImage.place(movie, CONTINUE_BUTTON, depth, 433 * 20, 351 * 20);
            case 276, 281, 501, 502, 505, 170, 174, 507, 487, 485 -> { return true; }
            default -> { return false; } // Retain the original named transition and its load event.
        }
        controlsPlacements++;
        return true;
    }

    boolean installBriefing(ByteArrayOutputStream movie, InstallAirportImage.Tag record, int frame) throws IOException {
        int code = record.code();
        int id = record.id();
        if (code == 36 && (id >= FIRST_BRIEFING_BITMAP && id < FIRST_BRIEFING_BITMAP + 6
                || id == SKIP_BITMAP || id == SKIP_BITMAP + 1)) return true;
        if (code == 32 && (id >= FIRST_BRIEFING_ART && id < FIRST_BRIEFING_ART + 6
                || id == SKIP_UP || id == SKIP_UP + 1)) return true;
        if (code == 34 && id == SKIP_BUTTON) return true;
        if (code == 34 && id == 531) {
            writeSuccessArt(movie, SKIP_UP, SKIP_BITMAP);
            writeSuccessArt(movie, SKIP_UP + 1, SKIP_BITMAP + 1);
            var button = pauseButton(record.body(), SKIP_UP);
            button[0] = (byte) SKIP_BUTTON;
            button[1] = (byte) (SKIP_BUTTON >> 8);
            VectorAircraft.tag(movie, code, button);
            return false;
        }
        if (frame < 19 || frame > 29 || (frame & 1) == 0 || (code != 26 && code != 70)) return false;
        byte[] body = record.body();
        if ((body[0] & 2) == 0) return false;
        int offset = code == 26 ? 1 : 2;
        int depth = VectorAircraft.u16(body, offset);
        int child = VectorAircraft.u16(body, offset + 2);
        int mission = (frame - 19) / 2 + 1;
        int art = FIRST_BRIEFING_ART + mission - 1;
        if (child == 518 || child == art) {
            InstallAirportImage.putTexture(movie, art, FIRST_BRIEFING_BITMAP + mission - 1, briefingPanel(mission),
                new VectorAircraft.Bounds(0, 0, 670 * 20, 450 * 20));
            InstallAirportImage.place(movie, art, depth, 0, 0);
            briefingPlacements++;
        } else if (child == ORIGINAL_CONTINUE_BUTTON || child == CONTINUE_BUTTON) {
            InstallAirportImage.place(movie, CONTINUE_BUTTON, depth, 433 * 20, 351 * 20);
            briefingPlacements++;
        } else if (child == 531 || child == SKIP_BUTTON) {
            InstallAirportImage.place(movie, SKIP_BUTTON, depth, 56 * 20, 351 * 20);
            briefingPlacements++;
        } else if (child == 489) {
            return false; // Preserve the named transition, including its load action.
        }
        return true;
    }

    boolean installTitle(ByteArrayOutputStream movie, InstallAirportImage.Tag record, int frame) throws IOException {
        int code = record.code();
        int id = record.id();
        if (code == 36 && id >= TITLE_BITMAP && id <= TITLE_BITMAP + 6) return true;
        if (code == 32 && id >= TITLE_ART && id <= TITLE_GAMES_UP + 1) return true;
        if (code == 34 && id >= TITLE_START_BUTTON && id <= TITLE_GAMES_BUTTON) return true;
        if (code == 34 && (id == 433 || id == 441)) {
            int art = id == 433 ? TITLE_START_UP : TITLE_GAMES_UP;
            int bitmap = TITLE_BITMAP + 1 + art - TITLE_START_UP;
            writeSuccessArt(movie, art, bitmap);
            writeSuccessArt(movie, art + 1, bitmap + 1);
            var button = pauseButton(record.body(), art);
            int buttonId = id == 433 ? TITLE_START_BUTTON : TITLE_GAMES_BUTTON;
            button[0] = (byte) buttonId;
            button[1] = (byte) (buttonId >> 8);
            VectorAircraft.tag(movie, code, button);
            titleButtons++;
            return false;
        }
        if (frame != TITLE_FRAME || (code != 26 && code != 70)) return false;
        byte[] placement = record.body();
        if ((placement[0] & 2) == 0) return false;
        int offset = code == 26 ? 1 : 2;
        int depth = VectorAircraft.u16(placement, offset);
        int child = VectorAircraft.u16(placement, offset + 2);
        switch (child) {
            case 273, TITLE_ART -> {
                var source = ImageIO.read(Path.of("assets/title/tu95-title.jpg").toFile());
                if (source == null) throw new IOException("Unreadable HD title artwork");
                InstallAirportImage.putTexture(movie, TITLE_ART, TITLE_BITMAP, titleArt(source),
                    new VectorAircraft.Bounds(0, 0, 670 * 20, 450 * 20));
                InstallAirportImage.place(movie, TITLE_ART, depth, 0, 0);
            }
            case 433, TITLE_START_BUTTON ->
                InstallAirportImage.place(movie, TITLE_START_BUTTON, depth, TITLE_CONTENT_LEFT * 20, 216 * 20);
            case 441, TITLE_GAMES_BUTTON ->
                InstallAirportImage.place(movie, TITLE_GAMES_BUTTON, depth, TITLE_CONTENT_LEFT * 20, 270 * 20);
            case 437, TITLE_EMBED_BUTTON, 485, 276, 281, 487 -> { return true; }
            default -> { return false; } // Keep the transition and audio clips.
        }
        titlePlacements++;
        return true;
    }

    private static void moveMedalDisplay(ByteArrayOutputStream movie, int code, byte[] placement,
                                         int matrixStart) throws IOException {
        if (VectorAircraft.signedBits(placement, matrixStart * 8, 2) != 0) {
            throw new IOException("Unexpected medal display transform");
        }
        int width = VectorAircraft.signedBits(placement, matrixStart * 8 + 2, 5) & 31;
        int matrixEnd = matrixStart + (7 + 2 * width + 7) / 8;
        int filterStart = matrixEnd + 2; // The placement has a ratio before the filter list.
        boolean removeGlow = code == 70 && (placement[1] & 1) != 0;
        if (removeGlow && ((placement[0] & 0x78) != 0x10 || filterStart + 17 > placement.length
                || placement[filterStart] != 1 || placement[filterStart + 1] != 2)) {
            throw new IOException("Unexpected campaign medal glow filter");
        }
        var matrix = new VectorAircraft.Bits();
        matrix.put(0, 2);
        matrix.put(17, 5);
        matrix.put(195 * 20, 17);
        matrix.put(156 * 20, 17);
        var result = new ByteArrayOutputStream();
        byte[] prefix = java.util.Arrays.copyOf(placement, matrixStart);
        if (removeGlow) prefix[1] &= ~1;
        result.write(prefix);
        result.write(matrix.finish());
        if (removeGlow) {
            result.write(placement, matrixEnd, 2);
            int clipsStart = filterStart + 17;
            result.write(placement, clipsStart, placement.length - clipsStart);
        } else {
            result.write(placement, matrixEnd, placement.length - matrixEnd);
        }
        VectorAircraft.tag(movie, code, result.toByteArray());
    }

    private static void writeMedalDisplay(ByteArrayOutputStream movie, InstallAirportImage.Tag record)
            throws IOException {
        var medals = readPauseImage("campaign-medals.png");
        if (medals.getWidth() != 900 || medals.getHeight() != 360) {
            throw new IOException("Expected three 300 × 360 campaign medals");
        }
        var bounds = new VectorAircraft.Bounds(0, 0, MEDAL_CARD_WIDTH * 20, MEDAL_CARD_HEIGHT * 20);
        String[] labels = {"GOLD MEDAL", "SILVER MEDAL", "BRONZE MEDAL"};
        for (int tier = 0; tier < labels.length; tier++) {
            var card = new BufferedImage(MEDAL_CARD_WIDTH * 3, MEDAL_CARD_HEIGHT * 3,
                BufferedImage.TYPE_INT_ARGB);
            var g = card.createGraphics();
            try {
                g.scale(3, 3);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.setFont(RESULTS_FONT.deriveFont(20f));
                g.setColor(switch (tier) {
                    case 0 -> new Color(246, 210, 138);
                    case 1 -> new Color(214, 226, 229);
                    default -> new Color(237, 176, 135);
                });
                String label = labels[tier];
                g.drawString(label, (MEDAL_CARD_WIDTH - g.getFontMetrics().stringWidth(label)) / 2f, 20);
                g.drawImage(medals.getSubimage(tier * 300, 0, 300, 360),
                    (MEDAL_CARD_WIDTH - 94) / 2, 28, 94, 113, null);
            } finally {
                g.dispose();
            }
            InstallAirportImage.putTexture(movie, FIRST_MEDAL_ART + tier, FIRST_MEDAL_BITMAP + tier, card, bounds);
        }
        var timeline = new ByteArrayOutputStream();
        timeline.write(record.body(), 0, 4);
        int tier = 0;
        for (var tag : InstallAirportImage.readTags(record.body(), 4)) {
            if (tag.code() == 26 || tag.code() == 70 || tag.code() == 28) continue;
            if (tag.code() == 1) {
                if (tier >= labels.length) throw new IOException("Unexpected medal frame count");
                if (tier != 0) VectorAircraft.tag(timeline, 28, new byte[]{1, 0});
                InstallAirportImage.place(timeline, FIRST_MEDAL_ART + tier++, 1, 0, 0);
            }
            timeline.write(tag.encoded());
        }
        if (tier != labels.length) throw new IOException("Missing medal frames");
        VectorAircraft.tag(movie, 39, timeline.toByteArray());
    }

    boolean installSuccess(ByteArrayOutputStream movie, InstallAirportImage.Tag record, int frame) throws IOException {
        int code = record.code();
        int id = record.id();
        if (code == 36 && id >= FIRST_MEDAL_BITMAP && id < FIRST_MEDAL_BITMAP + 3) return true;
        if (code == 32 && id >= FIRST_MEDAL_ART && id < FIRST_MEDAL_ART + 3) return true;
        if (code == 39 && id == MEDAL_DISPLAY) {
            writeMedalDisplay(movie, record);
            return true;
        }
        if (code == 36 && id >= FIRST_SUCCESS_BITMAP && id < FIRST_SUCCESS_BITMAP + 7) return true;
        if (code == 32 && (id == CAMPAIGN_BACKDROP || id >= CONTINUE_UP && id <= CAMPAIGN_MENU_UP + 1)) return true;
        if (code == 34 && id == CONTINUE_BUTTON) return true;
        if (id == CAMPAIGN_TITLE || id == MEDAL_CAPTION) {
            if (code == 74) return true;
            if (code == 11 || code == 32) {
                writeSuccessArt(movie, id, FIRST_SUCCESS_BITMAP + (id == CAMPAIGN_TITLE ? 5 : 6));
                return true;
            }
        }
        if (code == 34 && id == ORIGINAL_CONTINUE_BUTTON) {
            writeSuccessArt(movie, CONTINUE_UP, FIRST_SUCCESS_BITMAP + 1);
            writeSuccessArt(movie, CONTINUE_UP + 1, FIRST_SUCCESS_BITMAP + 2);
            byte[] button = pauseButton(record.body(), CONTINUE_UP);
            button[0] = (byte) CONTINUE_BUTTON;
            button[1] = (byte) (CONTINUE_BUTTON >> 8);
            VectorAircraft.tag(movie, code, button);
            return false;
        }
        if (code == 34 && id == CAMPAIGN_MENU_BUTTON) {
            writeSuccessArt(movie, CAMPAIGN_MENU_UP, FIRST_SUCCESS_BITMAP + 3);
            writeSuccessArt(movie, CAMPAIGN_MENU_UP + 1, FIRST_SUCCESS_BITMAP + 4);
            VectorAircraft.tag(movie, code, pauseButton(record.body(), CAMPAIGN_MENU_UP));
            return true;
        }
        if (code != 26 && code != 70) return false;
        byte[] placement = record.body();
        int offset = code == 26 ? 1 : 2;
        if ((placement[0] & 2) == 0) return false;
        int depth = VectorAircraft.u16(placement, offset);
        int child = VectorAircraft.u16(placement, offset + 2);
        if (frame != CAMPAIGN_END_FRAME) return false;
        switch (child) {
            case 273, CAMPAIGN_BACKDROP -> {
                writeSuccessArt(movie, CAMPAIGN_BACKDROP, FIRST_SUCCESS_BITMAP);
                InstallAirportImage.place(movie, CAMPAIGN_BACKDROP, depth, 0, 0);
                successFrames++;
            }
            case CAMPAIGN_TITLE -> InstallAirportImage.place(movie, child, depth, 175 * 20, 78 * 20);
            case MEDAL_CAPTION -> InstallAirportImage.place(movie, child, depth, 175 * 20, 126 * 20);
            case MEDAL_DISPLAY -> moveMedalDisplay(movie, code, placement, offset + 4);
            case CAMPAIGN_MENU_BUTTON -> InstallAirportImage.place(movie, child, depth, 244 * 20, 326 * 20);
            case 487, 522, 516, 441, 485 -> { } // Decorative legacy artwork and promotional links.
            default -> { return false; } // Preserve the named transition placement and its load script.
        }
        return true;
    }

    boolean installResults(ByteArrayOutputStream movie, InstallAirportImage.Tag record, int frame) throws IOException {
        int code = record.code();
        int id = record.id();
        if (code == 36 && id >= FIRST_RESULTS_BITMAP && id <= FIRST_RESULTS_BITMAP + 6) return true;
        if (code == 32 && id == RESULTS_BACKDROP) return true;
        int bitmap = resultsBitmap(id);
        if (bitmap != 0 && code == 74) return true;
        if (bitmap != 0 && (code == 11 || code == 32)) {
            var area = pauseBounds(id);
            InstallAirportImage.putTexture(movie, id, bitmap, pauseArt(id, area), area);
            resultsArtwork++;
            return true;
        }
        if (code == 34 && (id == RETRY_BUTTON || id == RESULTS_MENU_BUTTON)) {
            VectorAircraft.tag(movie, code, pauseButton(record.body(), id == RETRY_BUTTON ? RETRY_UP : RESULTS_MENU_UP));
            resultsArtwork++;
            return true;
        }
        if (frame != PILOT_DIED_FRAME && frame != MISSION_FAILED_FRAME) return false;
        // These two root frames have their own results scene and share the same buttons.
        if (code == 26 || code == 70 || (code == 28 && frame == MISSION_FAILED_FRAME)) return true;
        if (code != 1) return false;
        if (frame == PILOT_DIED_FRAME) {
            var area = pauseBounds(RESULTS_BACKDROP);
            InstallAirportImage.putTexture(movie, RESULTS_BACKDROP, FIRST_RESULTS_BITMAP,
                pauseArt(RESULTS_BACKDROP, area), area);
            InstallAirportImage.place(movie, RESULTS_BACKDROP, 1, 0, 0);
            InstallAirportImage.place(movie, RETRY_BUTTON, 12, RESULTS_ACTION_LEFT * 20, 199 * 20);
            InstallAirportImage.place(movie, RESULTS_MENU_BUTTON, 8, RESULTS_ACTION_LEFT * 20, 255 * 20);
            // Both result buttons call _root.bb. Preserve its instance name and load action.
            movie.write(resultsTransition.encoded());
        } else {
            VectorAircraft.tag(movie, 28, new byte[]{7, 0});
        }
        int heading = frame == PILOT_DIED_FRAME ? PILOT_DIED : MISSION_FAILED;
        InstallAirportImage.place(movie, heading, 7, (335 - RESULTS_HEADING_WIDTH / 2) * 20, 124 * 20);
        resultsFrames++;
        return false;
    }

    private static byte[] pauseButton(byte[] original, int art) throws IOException {
        int actionStart = 3 + VectorAircraft.u16(original, 3);
        if (actionStart <= 5 || actionStart >= original.length) {
            throw new IOException("Missing original pause button action");
        }
        var states = new ByteArrayOutputStream();
        for (int state : new int[]{1, 6, 8}) {
            states.write(state);
            VectorAircraft.little(states, state == 6 ? art + 1 : art, 2);
            VectorAircraft.little(states, 1, 2);
            states.write(0); // Identity MATRIX
            states.write(0); // Identity CXFORMWITHALPHA
        }
        states.write(0);

        var button = new ByteArrayOutputStream();
        button.write(original, 0, 3);
        VectorAircraft.little(button, states.size() + 2, 2);
        states.writeTo(button);
        button.write(original, actionStart, original.length - actionStart);
        return button.toByteArray();
    }

    private static byte[] pauseSprite(InstallAirportImage.Tag sprite) throws IOException {
        var result = new ByteArrayOutputStream();
        result.write(sprite.body(), 0, 4);
        int frame = 1;
        for (var record : InstallAirportImage.readTags(sprite.body(), 4)) {
            int code = record.code();
            // Frame 1 holds the in-game Menu toggle. Frame 2 is the paused overlay.
            if (frame == 2 && (code == 26 || code == 70)) continue;
            if (code == 1 && frame++ == 2) {
                InstallAirportImage.place(result, PAUSE_BACKDROP, 34, PAUSE_LEFT * 20, PAUSE_TOP * 20);
                InstallAirportImage.place(result, PAUSE_HEADER, 37, ACTION_LEFT * 20, 139 * 20);
                InstallAirportImage.place(result, RESUME_BUTTON, 42, ACTION_LEFT * 20, 208 * 20);
                InstallAirportImage.place(result, RESTART_BUTTON, 40, ACTION_LEFT * 20, 269 * 20);
                InstallAirportImage.place(result, MAIN_MENU_BUTTON, 46, ACTION_LEFT * 20, 330 * 20);
            }
            result.write(record.encoded());
        }
        if (frame != 3) throw new IOException("Unexpected pause timeline");
        return result.toByteArray();
    }

    private static BufferedImage menu(boolean hover) {
        var image = new BufferedImage(BUTTON_WIDTH * DENSITY, BUTTON_HEIGHT * DENSITY,
            BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.scale(DENSITY, DENSITY);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setPaint(new GradientPaint(0, 0, hover ? new Color(72, 101, 94) : new Color(50, 73, 71),
                0, BUTTON_HEIGHT, hover ? new Color(43, 65, 65) : new Color(22, 40, 40)));
            var outline = new RoundRectangle2D.Double(0.6, 0.6, BUTTON_WIDTH - 1.2, BUTTON_HEIGHT - 1.2, 5, 5);
            graphics.fill(outline);
            graphics.setColor(hover ? new Color(248, 195, 111) : new Color(129, 158, 150));
            graphics.setStroke(new BasicStroke(1.0f));
            graphics.draw(outline);
            graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
            String text = "MENU";
            var metrics = graphics.getFontMetrics();
            graphics.setColor(new Color(234, 243, 237));
            graphics.drawString(text, (BUTTON_WIDTH - metrics.stringWidth(text)) / 2f,
                (BUTTON_HEIGHT + metrics.getAscent() - metrics.getDescent()) / 2f);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static void writePlacement(ByteArrayOutputStream target, byte[] header, int scale, int y) throws IOException {
        var matrix = new VectorAircraft.Bits();
        matrix.put(scale == 65536 ? 0 : 1, 1);
        if (scale != 65536) {
            matrix.put(18, 5);
            matrix.put(scale, 18);
            matrix.put(scale, 18);
        }
        matrix.put(0, 1);
        matrix.put(y == 0 ? 0 : 10, 5);
        if (y != 0) {
            matrix.put(0, 10);
            matrix.put(y, 10);
        }
        var body = new ByteArrayOutputStream();
        body.write(header, 0, 5);
        body.write(matrix.finish());
        VectorAircraft.tag(target, 26, body.toByteArray());
    }

    private static byte[] adjustSprite(InstallAirportImage.Tag sprite) throws IOException {
        var result = new ByteArrayOutputStream();
        result.write(sprite.body(), 0, 4);
        int changes = 0;
        var mountedGauges = new java.util.HashSet<Integer>();
        for (var record : InstallAirportImage.readTags(sprite.body(), 4)) {
            byte[] placement = record.body();
            // These legacy speed/altitude move tags replace the full mount matrix
            // when the panel switches to its runway view.
            if (record.code() == 26 && placement[0] == 5 && sprite.id() == INSTRUMENT_PANEL
                    && mountedGauges.contains(VectorAircraft.u16(placement, 1))) {
                continue;
            }
            if (record.code() == 28 && sprite.id() == INSTRUMENT_PANEL) {
                mountedGauges.remove(VectorAircraft.u16(placement, 0));
            }
            if (record.code() == 26 && placement.length >= 6 && (placement[0] & 6) == 6) {
                int child = VectorAircraft.u16(placement, 3);
                if (sprite.id() == PLAYER_RADAR_MARKER && placement[0] == 6 && (child == 207 || child == 209)) {
                    // The cockpit moves the marker parent. Only the reticle and label move within it.
                    writePlacement(result, placement, child == 207 ? 45875 : 65536, child == 209 ? -100 : 0);
                    changes++;
                    continue;
                }
                if (sprite.id() == INSTRUMENT_PANEL && child == FLAP_SPRITE) {
                    int matrix = 5 * 8;
                    if (VectorAircraft.signedBits(placement, matrix, 2) != 0) {
                        throw new IOException("Unexpected flap indicator transform");
                    }
                    int width = VectorAircraft.signedBits(placement, matrix + 2, 5) & 31;
                    VectorAircraft.setBits(placement, matrix + 7, width, 167 * 20);
                    VectorAircraft.tag(result, 26, placement);
                    changes++;
                    continue;
                }
                if (sprite.id() == INSTRUMENT_PANEL && CockpitGauges.mountInHousing(result, record, child)) {
                    mountedGauges.add(VectorAircraft.u16(placement, 1));
                    changes++;
                    continue;
                }
            }
            result.write(record.encoded());
        }
        if (changes != (sprite.id() == INSTRUMENT_PANEL ? 10 : 2)) {
            throw new IOException("Missing cockpit layout placements in " + sprite.id());
        }
        return result.toByteArray();
    }

    boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag record) throws IOException {
        int code = record.code();
        int id = record.id();
        if (code == 36 && id >= FIRST_PAUSE_BITMAP && id < FIRST_PAUSE_BITMAP + 8) return true;
        if (code == 74 && id == PAUSE_HEADER) return true;
        int pauseBitmap = pauseBitmap(id);
        if ((code == 11 || code == 32) && pauseBitmap != 0) {
            var area = pauseBounds(id);
            InstallAirportImage.putTexture(movie, id, pauseBitmap, pauseArt(id, area), area);
            pauseUpdated++;
            return true;
        }
        if (code == 34) {
            int art = switch (id) {
                case RESTART_BUTTON -> RESTART_UP;
                case RESUME_BUTTON -> RESUME_UP;
                case MAIN_MENU_BUTTON -> MAIN_MENU_UP;
                default -> 0;
            };
            if (art != 0) {
                VectorAircraft.tag(movie, code, pauseButton(record.body(), art));
                pauseUpdated++;
                return true;
            }
        }
        if (code == 39 && id == PAUSE_SPRITE) {
            VectorAircraft.tag(movie, code, pauseSprite(record));
            pauseUpdated++;
            return true;
        }
        return installGameplayHud(movie, record, true);
    }

    boolean installGameplayHud(ByteArrayOutputStream movie, InstallAirportImage.Tag record, boolean restyleMenu)
            throws IOException {
        int code = record.code();
        int id = record.id();
        if (!restyleMenu && (id == MENU_UP || id == MENU_ACTIVE || id == MENU_HIT)) return false;
        if (code == 36 && (id == MENU_BITMAP || id == MENU_ACTIVE_BITMAP)) return true;
        if (code == 74 && (id == MENU_UP || id == MENU_ACTIVE)) return true;
        if ((code == 11 || code == 32) && (id == MENU_UP || id == MENU_ACTIVE)) {
            boolean hover = id == MENU_ACTIVE;
            InstallAirportImage.putTexture(movie, id, hover ? MENU_ACTIVE_BITMAP : MENU_BITMAP,
                hover ? active : up, MENU_BOUNDS);
        } else if ((code == 83 || code == 32) && id == MENU_HIT) {
            InstallAirportImage.putTextureShape(movie, id, MENU_BITMAP, up, MENU_HIT_BOUNDS);
        } else if (code == 39 && (id == PLAYER_RADAR_MARKER || id == INSTRUMENT_PANEL)) {
            byte[] adjusted = adjustSprite(record);
            if (!restyleMenu && id == INSTRUMENT_PANEL) {
                AirportDistanceHud.install(movie, adjusted);
            } else {
                VectorAircraft.tag(movie, 39, adjusted);
            }
        } else {
            return false;
        }
        updated++;
        return true;
    }

    void verifyGameplayHud(boolean restyleMenu) throws IOException {
        if (updated != (restyleMenu ? 5 : 2)) throw new IOException("Missing cockpit layout or Menu button definitions");
    }

    void verify() throws IOException {
        verifyGameplayHud(true);
        if (pauseUpdated != 12) throw new IOException("Missing pause menu definitions");
        if (resultsArtwork != 8 || resultsFrames != 2) throw new IOException("Missing mission results definitions");
        if (successFrames != 1) throw new IOException("Missing mission success screen placements");
        if (titlePlacements != 3 || titleButtons != 2) throw new IOException("Missing main menu definitions");
        if (controlsPlacements != 2) throw new IOException("Missing Controls screen definitions");
        if (briefingPlacements != 17) throw new IOException("Missing mission briefing placements");
    }
}
