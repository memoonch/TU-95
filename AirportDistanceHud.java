import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

final class AirportDistanceHud {

    private static final int TEXT = 3170;
    private static final int READOUT = 3171;
    private static final int TOWER = 3172;
    private static final int TOWER_BITMAP = 3173;
    // The cockpit sprite is mounted at the center of the original 670 x 450 stage.
    private static final int COCKPIT_X = 335;
    private static final int COCKPIT_Y = 225;
    private static final int UNITS_PER_KM = 1_000;
    private static final int NEARBY_DISTANCE = 20_000;
    private static final int PARATROOPER_MISSION_FRAME = 28;

    private static void string(ByteArrayOutputStream body, String value) throws IOException {
        body.write(value.getBytes(StandardCharsets.US_ASCII));
        body.write(0);
    }

    static void push(ByteArrayOutputStream actions, Object... values) throws IOException {
        var data = new ByteArrayOutputStream();
        for (Object value : values) {
            if (value instanceof Integer number) {
                data.write(7);
                VectorAircraft.little(data, number, 4);
            } else {
                data.write(0);
                string(data, (String)value);
            }
        }
        actions.write(0x96); // Push
        VectorAircraft.little(actions, data.size(), 2);
        actions.write(data.toByteArray());
    }

    static void coordinate(ByteArrayOutputStream action, String instance, String axis) throws IOException {
        push(action, "_root");
        action.write(0x1c); // GetVariable
        push(action, instance);
        action.write(0x4e); // GetMember
        push(action, axis);
        action.write(0x4e);
    }

    private static void math(ByteArrayOutputStream action, String method) throws IOException {
        math(action, method, 1);
    }

    static void math(ByteArrayOutputStream action, String method, int arguments) throws IOException {
        push(action, arguments, "Math");
        action.write(0x1c);
        push(action, method);
        action.write(0x52); // CallMethod
    }

    private static byte[] update() throws IOException {
        var action = new ByteArrayOutputStream();
        push(action, "airportOffset");
        coordinate(action, "Airport", "_x");
        coordinate(action, "hero", "_x");
        action.write(0x0b); // Subtract
        action.write(0x3c); // DefineLocal
        push(action, "airportRange", "airportOffset");
        action.write(0x1c);
        math(action, "abs");
        action.write(0x3c);
        push(action, "this");
        action.write(0x1c);
        push(action, "_visible", "airportRange");
        action.write(0x1c);
        push(action, NEARBY_DISTANCE + 1);
        action.write(0x48); // Less2
        push(action, "airportRange");
        action.write(0x1c); // GetVariable
        push(action, 1, "isFinite");
        action.write(0x3d); // CallFunction
        action.write(0x10); // And
        push(action, "_root");
        action.write(0x1c);
        push(action, "_currentframe");
        action.write(0x4e);
        push(action, PARATROOPER_MISSION_FRAME);
        action.write(0x49); // Equals2
        action.write(0x12); // Not
        action.write(0x10); // And
        action.write(0x4f); // SetMember

        var position = new ByteArrayOutputStream();
        push(position, "this");
        position.write(0x1c);
        push(position, "_x", 603 - COCKPIT_X, 591, "airportOffset");
        position.write(0x1c);
        push(position, 0);
        position.write(0x48); // Offset < 0
        position.write(0x0c); // Multiply
        position.write(0x0b); // Subtract
        position.write(0x4f);

        push(position, "targetY", 390 - COCKPIT_Y, 105 - COCKPIT_Y, 205 - COCKPIT_Y);
        coordinate(position, "Airport", "_y");
        coordinate(position, "hero", "_y");
        position.write(0x0b);
        push(position, 12);
        position.write(0x0d); // Divide
        position.write(0x0a); // Add
        math(position, "max", 2);
        math(position, "min", 2);
        position.write(0x3c);

        push(position, "this");
        position.write(0x1c);
        push(position, "_y", "this");
        position.write(0x1c);
        push(position, "_y");
        position.write(0x4e);
        push(position, "targetY");
        position.write(0x1c);
        push(position, "this");
        position.write(0x1c);
        push(position, "_y");
        position.write(0x4e);
        position.write(0x0b);
        push(position, 8);
        position.write(0x0d);
        position.write(0x0a);
        position.write(0x4f);
        push(position, "tenths", "airportRange");
        position.write(0x1c);
        push(position, UNITS_PER_KM / 10);
        position.write(0x0d);
        math(position, "round");
        position.write(0x3c);

        var repaint = new ByteArrayOutputStream();
        push(repaint, "this");
        repaint.write(0x1c);
        push(repaint, "displayedTenths", "tenths");
        repaint.write(0x1c);
        repaint.write(0x4f);
        for (int layer = 0; layer < 5; layer++) {
            push(repaint, "this");
            repaint.write(0x1c);
            push(repaint, "distanceLayer" + layer);
            repaint.write(0x4e);
            push(repaint, "htmlText", "<p align='center'><font face='_sans' size='12' color='"
                + (layer == 4 ? "#A00000" : "#FFFFFF") + "'><b>");
            push(repaint, "tenths");
            repaint.write(0x1c);
            push(repaint, 10);
            repaint.write(0x0d);
            repaint.write(0x47); // Add2 (string concatenation)
            push(repaint, " km</b></font></p>");
            repaint.write(0x47);
            repaint.write(0x4f);
        }
        push(position, "this");
        position.write(0x1c);
        push(position, "displayedTenths");
        position.write(0x4e);
        push(position, "tenths");
        position.write(0x1c);
        position.write(0x49); // Equals2
        position.write(0x9d); // Skip text layout when the displayed value is unchanged.
        VectorAircraft.little(position, 2, 2);
        VectorAircraft.little(position, repaint.size(), 2);
        position.write(repaint.toByteArray());
        push(action, "this");
        action.write(0x1c);
        push(action, "_visible");
        action.write(0x4e);
        action.write(0x12); // Not
        action.write(0x9d); // If hidden, skip position and text updates
        VectorAircraft.little(action, 2, 2);
        VectorAircraft.little(action, position.size(), 2);
        action.write(position.toByteArray());
        action.write(0);
        return action.toByteArray();
    }

    static byte[] matrix(int x, int y) {
        var bits = new VectorAircraft.Bits();
        bits.put(0, 2);
        bits.put(16, 5);
        bits.put(x * 20, 16);
        bits.put(y * 20, 16);
        return bits.finish();
    }

    private static void writeDefinitions(ByteArrayOutputStream movie) throws IOException {
        var text = new ByteArrayOutputStream();
        VectorAircraft.little(text, TEXT, 2);
        text.write(ReviewGeneratedRoll.rect(0, 0, 54 * 20, 17 * 20));
        text.write(0x08); // ReadOnly
        text.write(0x12); // NoSelect, HTML
        string(text, "");
        VectorAircraft.tag(movie, 37, text.toByteArray());

        var tower = new java.awt.image.BufferedImage(84, 66, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var graphics = tower.createGraphics();
        graphics.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
            java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.scale(3, 3);
        var silhouette = new java.awt.Polygon(
            new int[]{3, 10, 10, 7, 7, 13, 13, 15, 15, 21, 21, 18, 18, 25, 25, 3},
            new int[]{19, 19, 12, 8, 6, 6, 2, 2, 6, 6, 8, 12, 19, 19, 21, 21}, 16);
        graphics.setColor(java.awt.Color.WHITE);
        graphics.setStroke(new java.awt.BasicStroke(2, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
        graphics.draw(silhouette);
        graphics.setColor(new java.awt.Color(160, 0, 0));
        graphics.fill(silhouette);
        graphics.setColor(java.awt.Color.WHITE);
        graphics.fillRect(10, 8, 8, 2);
        graphics.dispose();
        InstallAirportImage.putTexture(movie, TOWER, TOWER_BITMAP, tower,
            new VectorAircraft.Bounds(0, 0, 28 * 20, 22 * 20));

        var sprite = new ByteArrayOutputStream();
        VectorAircraft.little(sprite, READOUT, 2);
        VectorAircraft.little(sprite, 1, 2);
        int[][] offsets = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}, {0, 0}};
        for (int i = 0; i < offsets.length; i++) {
            var placement = new ByteArrayOutputStream();
            placement.write(0x26); // Character, matrix, name
            VectorAircraft.little(placement, i + 1, 2);
            VectorAircraft.little(placement, TEXT, 2);
            placement.write(matrix(offsets[i][0], offsets[i][1]));
            string(placement, "distanceLayer" + i);
            VectorAircraft.tag(sprite, 26, placement.toByteArray());
        }
        InstallAirportImage.place(sprite, TOWER, 6, 13 * 20, 17 * 20);
        VectorAircraft.tag(sprite, 1, new byte[0]);
        VectorAircraft.tag(sprite, 0, new byte[0]);
        VectorAircraft.tag(movie, 39, sprite.toByteArray());
    }

    private static void placeReadout(ByteArrayOutputStream cockpit) throws IOException {
        placeIndicator(cockpit, READOUT, 120, 603 - COCKPIT_X, 205 - COCKPIT_Y, update());
    }

    static void placeIndicator(ByteArrayOutputStream cockpit, int symbol, int depth, int x, int y,
                               byte[] actions) throws IOException {
        placeIndicator(cockpit, symbol, depth, x, y, null, actions);
    }

    static void placeIndicator(ByteArrayOutputStream cockpit, int symbol, int depth, int x, int y,
                               String name, byte[] actions) throws IOException {
        var placement = new ByteArrayOutputStream();
        placement.write(name == null ? 0x86 : 0xa6); // Character, matrix, optional name, clip actions
        VectorAircraft.little(placement, depth, 2);
        VectorAircraft.little(placement, symbol, 2);
        placement.write(matrix(x, y));
        if (name != null) string(placement, name);
        VectorAircraft.little(placement, 0, 2);
        VectorAircraft.little(placement, 2, 4); // EnterFrame
        VectorAircraft.little(placement, 2, 4);
        VectorAircraft.little(placement, actions.length, 4);
        placement.write(actions);
        VectorAircraft.little(placement, 0, 4);
        VectorAircraft.tag(cockpit, 26, placement.toByteArray());
    }

    static void install(ByteArrayOutputStream movie, byte[] original) throws IOException {
        writeDefinitions(movie);
        RefuelingDirectionHud.writeDefinitions(movie);
        var cockpit = new ByteArrayOutputStream();
        cockpit.write(original, 0, 4);
        placeReadout(cockpit);
        RefuelingDirectionHud.place(cockpit);
        for (var tag : InstallAirportImage.readTags(original, 4)) {
            if (RefuelingDirectionHud.isLegacyContact(tag)) {
                RefuelingDirectionHud.placeRadarContact(cockpit);
            } else {
                cockpit.write(tag.encoded());
            }
        }
        VectorAircraft.tag(movie, 39, cockpit.toByteArray());

    }
}
