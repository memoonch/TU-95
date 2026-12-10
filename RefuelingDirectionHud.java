import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

final class RefuelingDirectionHud {
    private static final int ARROW = 3175;
    private static final int BITMAP = 3176;
    private static final int INDICATOR = 3177;
    private static final int RADAR_MARKER = 3180;
    private static final int RADAR_BITMAP = 3181;
    private static final int RADAR_CONTACT = 3182;
    private static final int LEGACY_CONTACT = 215;
    private static final int LEGACY_CONTACT_DEPTH = 57;
    private static final int REFUELING_FRAME = 22;
    private static final int LEGACY_FIGHTER_ART = 3183;
    private static final int LEGACY_FIGHTER = 1052;
    private static final int CENTER_X = 335;
    private static final int CENTER_Y = 225;

    static void writeDefinitions(ByteArrayOutputStream movie) throws IOException {
        var image = new BufferedImage(72, 72, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.scale(3, 3);
            var arrow = new Polygon(new int[]{3, 12, 12, 21, 12, 12, 3},
                new int[]{9, 9, 5, 12, 19, 15, 15}, 7);
            graphics.setColor(Color.WHITE);
            graphics.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            graphics.draw(arrow);
            graphics.setColor(new Color(160, 0, 0));
            graphics.fill(arrow);
        } finally {
            graphics.dispose();
        }
        InstallAirportImage.putTexture(movie, ARROW, BITMAP, image,
            new VectorAircraft.Bounds(-240, -240, 240, 240));
        writeIndicator(movie, INDICATOR, ARROW);

        var radar = new BufferedImage(36, 24, BufferedImage.TYPE_INT_ARGB);
        var marker = radar.createGraphics();
        try {
            marker.scale(3, 3);
            marker.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            var fighter = new Polygon(new int[]{1, 4, 3, 6, 8, 11, 8, 6, 3, 4},
                new int[]{4, 3, 1, 1, 3, 4, 5, 7, 7, 5}, 10);
            marker.setColor(new Color(23, 35, 31));
            marker.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            marker.draw(fighter);
            marker.setColor(new Color(173, 246, 228));
            marker.fill(fighter);
        } finally {
            marker.dispose();
        }
        InstallAirportImage.putTexture(movie, RADAR_MARKER, RADAR_BITMAP, radar,
            new VectorAircraft.Bounds(-120, -80, 120, 80));
        writeIndicator(movie, RADAR_CONTACT, RADAR_MARKER);
    }

    private static void writeIndicator(ByteArrayOutputStream movie, int id, int shape) throws IOException {
        var sprite = new ByteArrayOutputStream();
        VectorAircraft.little(sprite, id, 2);
        VectorAircraft.little(sprite, 1, 2);
        InstallAirportImage.place(sprite, shape, 1, 0, 0);
        VectorAircraft.tag(sprite, 1, new byte[0]);
        VectorAircraft.tag(sprite, 0, new byte[0]);
        VectorAircraft.tag(movie, 39, sprite.toByteArray());
    }

    private static void radarAxis(ByteArrayOutputStream action, String axis, int scale, int origin,
                                  int min, int max) throws IOException {
        variable(action, "this");
        AirportDistanceHud.push(action, axis, max);
        AirportDistanceHud.push(action, min);
        AirportDistanceHud.coordinate(action, "friend", axis);
        AirportDistanceHud.push(action, scale);
        action.write(0x0d);
        AirportDistanceHud.push(action, origin);
        action.write(0x0b);
        AirportDistanceHud.math(action, "max", 2);
        AirportDistanceHud.math(action, "min", 2);
        action.write(0x4f);
    }

    static void placeRadarContact(ByteArrayOutputStream cockpit) throws IOException {
        var action = new ByteArrayOutputStream();
        variable(action, "this");
        AirportDistanceHud.push(action, "_visible");
        variable(action, "_root");
        member(action, "friend");
        action.write(0x12);
        action.write(0x12);
        action.write(0x4f);
        // Match the original radar projection, keeping the icon inside the scan window.
        radarAxis(action, "_x", 1000, 305, 22 - CENTER_X, 262 - CENTER_X);
        radarAxis(action, "_y", 200, 135, 19 - CENTER_Y, 90 - CENTER_Y);
        action.write(0);
        AirportDistanceHud.placeIndicator(cockpit, RADAR_CONTACT, LEGACY_CONTACT_DEPTH, -400, -250,
            action.toByteArray());
    }

    private static void variable(ByteArrayOutputStream action, String name) throws IOException {
        AirportDistanceHud.push(action, name);
        action.write(0x1c);
    }

    private static void member(ByteArrayOutputStream action, String name) throws IOException {
        AirportDistanceHud.push(action, name);
        action.write(0x4e);
    }

    private static void refuelingPending(ByteArrayOutputStream action) throws IOException {
        variable(action, "_root");
        member(action, "petrolDone");
        action.write(0x12); // Not
    }

    static boolean installMissionGuidance(ByteArrayOutputStream movie, InstallAirportImage.Tag tag, int frame)
            throws IOException {
        if (frame == REFUELING_FRAME && tag.code() == 1) {
            // A retry starts a new refueling objective on the same root timeline.
            var reset = new ByteArrayOutputStream();
            variable(reset, "_root");
            AirportDistanceHud.push(reset, "petrolDone", 0);
            reset.write(0x4f);
            reset.write(0);
            VectorAircraft.tag(movie, 12, reset.toByteArray());
        }
        if (tag.code() != 39 || tag.id() != LEGACY_FIGHTER) return false;

        // The mission script toggles the parent marker's visibility every frame.
        // Hide its artwork independently, retaining the original placement and filters.
        var artwork = new ByteArrayOutputStream();
        VectorAircraft.little(artwork, LEGACY_FIGHTER_ART, 2);
        artwork.write(tag.body(), 2, tag.body().length - 2);
        VectorAircraft.tag(movie, 39, artwork.toByteArray());

        var visibility = new ByteArrayOutputStream();
        variable(visibility, "this");
        AirportDistanceHud.push(visibility, "_visible");
        variable(visibility, "_root");
        member(visibility, "_currentframe");
        AirportDistanceHud.push(visibility, REFUELING_FRAME);
        visibility.write(0x49); // Equals2
        visibility.write(0x12); // Not
        refuelingPending(visibility);
        visibility.write(0x11); // Or
        visibility.write(0x4f); // SetMember
        visibility.write(0);

        var marker = new ByteArrayOutputStream();
        VectorAircraft.little(marker, LEGACY_FIGHTER, 2);
        VectorAircraft.little(marker, 1, 2);
        AirportDistanceHud.placeIndicator(marker, LEGACY_FIGHTER_ART, 1, 0, 0, visibility.toByteArray());
        VectorAircraft.tag(marker, 1, new byte[0]);
        VectorAircraft.tag(marker, 0, new byte[0]);
        VectorAircraft.tag(movie, 39, marker.toByteArray());
        return true;
    }

    private static void offset(ByteArrayOutputStream action, String name, String axis, int center)
            throws IOException {
        AirportDistanceHud.push(action, name);
        AirportDistanceHud.coordinate(action, "friend", axis);
        variable(action, "_root");
        member(action, axis);
        action.write(0x0a); // Add camera translation to world position.
        AirportDistanceHud.push(action, center);
        action.write(0x0b);
        action.write(0x3c);
    }

    private static void absolute(ByteArrayOutputStream action, String name) throws IOException {
        variable(action, name);
        AirportDistanceHud.math(action, "abs", 1);
    }

    private static void mount(ByteArrayOutputStream action, String axis, String offset, int center)
            throws IOException {
        variable(action, "this");
        AirportDistanceHud.push(action, axis, center);
        variable(action, offset);
        variable(action, "edgeScale");
        action.write(0x0c);
        action.write(0x0a);
        variable(action, "_root");
        member(action, axis);
        action.write(0x0b);
        variable(action, "this");
        member(action, "_parent");
        member(action, axis);
        action.write(0x0b);
        action.write(0x4f);
    }

    static boolean isLegacyContact(InstallAirportImage.Tag tag) {
        byte[] body = tag.body();
        return (tag.code() == 26 && body.length >= 5 && (body[0] & 2) != 0
                && VectorAircraft.u16(body, 1) == LEGACY_CONTACT_DEPTH
                && VectorAircraft.u16(body, 3) == LEGACY_CONTACT);
    }

    static void place(ByteArrayOutputStream cockpit) throws IOException {
        var actions = new ByteArrayOutputStream();
        offset(actions, "jetX", "_x", CENTER_X);
        offset(actions, "jetY", "_y", CENTER_Y);
        variable(actions, "this");
        AirportDistanceHud.push(actions, "_visible", CENTER_X + 20);
        absolute(actions, "jetX");
        actions.write(0x48); // Horizontal margin accounts for the aircraft silhouette.
        AirportDistanceHud.push(actions, CENTER_Y + 14);
        absolute(actions, "jetY");
        actions.write(0x48);
        actions.write(0x11); // Or. A missing friend produces NaN and hides the arrow.
        refuelingPending(actions);
        actions.write(0x10); // And
        actions.write(0x4f);
        var paint = new ByteArrayOutputStream();
        AirportDistanceHud.push(paint, "edgeScale", 307);
        absolute(paint, "jetX");
        paint.write(0x0d);
        AirportDistanceHud.push(paint, 196);
        absolute(paint, "jetY");
        paint.write(0x0d);
        AirportDistanceHud.math(paint, "min", 2);
        paint.write(0x3c);
        mount(paint, "_x", "jetX", CENTER_X);
        mount(paint, "_y", "jetY", CENTER_Y);
        variable(paint, "this");
        AirportDistanceHud.push(paint, "_rotation");
        variable(paint, "jetX");
        variable(paint, "jetY");
        AirportDistanceHud.math(paint, "atan2", 2);
        AirportDistanceHud.push(paint, 57296);
        paint.write(0x0c);
        AirportDistanceHud.push(paint, 1000);
        paint.write(0x0d);
        paint.write(0x4f);
        variable(actions, "this");
        member(actions, "_visible");
        actions.write(0x12);
        actions.write(0x9d);
        VectorAircraft.little(actions, 2, 2);
        VectorAircraft.little(actions, paint.size(), 2);
        actions.write(paint.toByteArray());
        actions.write(0);
        AirportDistanceHud.placeIndicator(cockpit, INDICATOR, 121, 0, 0, actions.toByteArray());
    }
}
