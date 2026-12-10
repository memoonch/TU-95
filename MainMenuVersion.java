import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

final class MainMenuVersion {
    private static final int CLIP = 3900;
    private static final int BADGE = 3901;
    private static final int CLOSE = 3902;
    private static final int PANEL = 3903;
    private static final int DEPTH = 100;
    private static final int RIGHT = 658;
    private static final int BADGE_Y = 419;
    private static final int BADGE_WIDTH = 37;
    private static final int BUTTON_HEIGHT = 18;
    private static final int PANEL_WIDTH = 225;
    private static final int PANEL_HEIGHT = 102;
    private static final int PANEL_Y = BADGE_Y - PANEL_HEIGHT - 5;
    private static final Color INK = new Color(255, 240, 239);
    private static final Color RED = new Color(220, 48, 57);

    static void write(ByteArrayOutputStream movie) throws IOException {
        writeButton(movie, BADGE, "v1.1", BADGE_WIDTH, 1);
        writeButton(movie, CLOSE, "×", 18, 0);
        int panelWidth = PANEL_WIDTH;
        int panelHeight = PANEL_HEIGHT;
        var image = new BufferedImage(panelWidth * 3, panelHeight * 3, BufferedImage.TYPE_INT_ARGB);
        var g = graphics(image);
        try {
            g.setColor(new Color(23, 19, 21));
            g.fillRoundRect(1, 1, panelWidth - 2, panelHeight - 2, 8, 8);
            g.setColor(new Color(144, 80, 86));
            g.drawRoundRect(1, 1, panelWidth - 2, panelHeight - 2, 8, 8);
            g.setColor(RED);
            g.fillRoundRect(8, 1, panelWidth - 16, 2, 2, 2);
            g.setColor(INK);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            g.drawString("What's new", 12, 21);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            int y = 39;
            for (String line : new String[]{
                "HD title art and loading screen",
                "Updated cockpit and tutorial art",
                "Animated propellers and faster roll",
                "Refueling and airport HUD fixes"
            }) {
                g.setColor(RED);
                g.fillOval(13, y - 5, 3, 3);
                g.setColor(INK);
                g.drawString(line, 22, y);
                y += 16;
            }
        } finally {
            g.dispose();
        }
        InstallAirportImage.putTexture(movie, PANEL, 3913, image,
            new VectorAircraft.Bounds(0, 0, panelWidth * 20, panelHeight * 20));

        var clip = new ByteArrayOutputStream();
        VectorAircraft.little(clip, CLIP, 2);
        VectorAircraft.little(clip, 2, 2);
        InstallAirportImage.place(clip, BADGE, 1, (RIGHT - BADGE_WIDTH) * 20, BADGE_Y * 20);
        stopFrame(clip);
        InstallAirportImage.place(clip, PANEL, 2, (RIGHT - panelWidth) * 20, PANEL_Y * 20);
        InstallAirportImage.place(clip, CLOSE, 3, (RIGHT - 24) * 20, (PANEL_Y + 6) * 20);
        stopFrame(clip);
        VectorAircraft.tag(clip, 0, new byte[0]);
        VectorAircraft.tag(movie, 39, clip.toByteArray());
    }

    static void place(ByteArrayOutputStream movie) throws IOException {
        var actions = new ByteArrayOutputStream();
        readClipProperty(actions, "_currentframe");
        AirportDistanceHud.push(actions, 2);
        actions.write(0x49); // Popup is open.

        readClipProperty(actions, "_xmouse");
        AirportDistanceHud.push(actions, RIGHT - PANEL_WIDTH);
        actions.write(0x48); // Pointer is left of the popup.
        AirportDistanceHud.push(actions, RIGHT);
        readClipProperty(actions, "_xmouse");
        actions.write(0x48);
        actions.write(0x11); // Or
        readClipProperty(actions, "_ymouse");
        AirportDistanceHud.push(actions, PANEL_Y);
        actions.write(0x48);
        actions.write(0x11);
        AirportDistanceHud.push(actions, BADGE_Y + BUTTON_HEIGHT);
        readClipProperty(actions, "_ymouse");
        actions.write(0x48);
        actions.write(0x11);
        // Keep the popup open while crossing the gap directly above the badge.
        AirportDistanceHud.push(actions, PANEL_Y + PANEL_HEIGHT);
        readClipProperty(actions, "_ymouse");
        actions.write(0x48);
        readClipProperty(actions, "_xmouse");
        AirportDistanceHud.push(actions, RIGHT - BADGE_WIDTH);
        actions.write(0x48);
        actions.write(0x10); // And
        actions.write(0x11);
        actions.write(0x10);
        actions.write(new byte[]{(byte) 0x9d, 2, 0, 1, 0, 0}); // If true, skip End.
        AirportDistanceHud.push(actions, 1, 1, "this");
        actions.write(0x1c);
        AirportDistanceHud.push(actions, "gotoAndStop");
        actions.write(0x52);
        actions.write(0x17); // Discard the method result.
        actions.write(0);
        AirportDistanceHud.placeIndicator(movie, CLIP, DEPTH, 0, 0, actions.toByteArray());
    }

    private static void readClipProperty(ByteArrayOutputStream actions, String property) throws IOException {
        AirportDistanceHud.push(actions, "this");
        actions.write(0x1c);
        AirportDistanceHud.push(actions, property);
        actions.write(0x4e);
    }

    static void remove(ByteArrayOutputStream movie) throws IOException {
        var removal = new ByteArrayOutputStream();
        VectorAircraft.little(removal, DEPTH, 2);
        VectorAircraft.tag(movie, 28, removal.toByteArray());
    }

    private static void stopFrame(ByteArrayOutputStream clip) throws IOException {
        VectorAircraft.tag(clip, 12, new byte[]{7, 0});
        VectorAircraft.tag(clip, 1, new byte[0]);
    }

    private static Graphics2D graphics(BufferedImage image) {
        var g = image.createGraphics();
        g.scale(3, 3);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    private static void writeButton(ByteArrayOutputStream movie, int id, String label,
                                    int width, int destination) throws IOException {
        int shape = id + 20;
        var image = new BufferedImage(width * 3, 18 * 3, BufferedImage.TYPE_INT_ARGB);
        var g = graphics(image);
        try {
            g.setColor(new Color(36, 24, 27));
            g.fillRoundRect(1, 1, width - 2, 16, 5, 5);
            g.setColor(RED);
            g.drawRoundRect(1, 1, width - 2, 16, 5, 5);
            g.setColor(INK);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            g.drawString(label, (width - g.getFontMetrics().stringWidth(label)) / 2, 13);
        } finally {
            g.dispose();
        }
        InstallAirportImage.putTexture(movie, shape, id + 10, image,
            new VectorAircraft.Bounds(0, 0, width * 20, 18 * 20));

        var button = new ByteArrayOutputStream();
        VectorAircraft.little(button, id, 2);
        button.write(0); // TrackAsMenu
        VectorAircraft.little(button, 10, 2); // ActionOffset
        button.write(15); // Hit, down, over and up
        VectorAircraft.little(button, shape, 2);
        VectorAircraft.little(button, 1, 2);
        button.write(new byte[]{0, 0, 0}); // Identity transform, identity color, end of states
        VectorAircraft.little(button, 0, 2); // Last conditional action
        VectorAircraft.little(button, 8, 2); // Mouse release over the button
        button.write(new byte[]{(byte) 0x81, 2, 0, (byte) destination, 0, 7, 0});
        VectorAircraft.tag(movie, 34, button.toByteArray());
    }
}
