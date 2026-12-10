import java.io.ByteArrayOutputStream;
import java.io.IOException;

final class MenuKeyboardShortcuts {
    private static final int START = 433;
    private static final int CONTINUE = 498;
    private static final int RETRY = 515;
    private static final int PAUSE = 798;
    private int installed;

    boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag tag) throws IOException {
        if (tag.code() != 34) return false;
        int[] keys = switch (tag.id()) {
            case START, CONTINUE, RETRY -> new int[]{' '};
            case PAUSE -> new int[]{'p', 'P'};
            default -> new int[0];
        };
        if (keys.length == 0) return false;
        byte[] button = tag.body();
        int action = 3 + VectorAircraft.u16(button, 3);
        if (VectorAircraft.u16(button, action) != 0 || VectorAircraft.u16(button, action + 2) != 8) {
            throw new IOException("Unexpected mouse-release action for button " + tag.id());
        }
        var result = new ByteArrayOutputStream();
        result.write(button, 0, action);
        int eventLength = button.length - action;
        VectorAircraft.little(result, eventLength, 2);
        result.write(button, action + 2, eventLength - 2);
        for (int i = 0; i < keys.length; i++) {
            VectorAircraft.little(result, i + 1 == keys.length ? 0 : eventLength, 2);
            // CondKeyPress occupies the top seven bits of the second condition byte.
            VectorAircraft.little(result, keys[i] << 9, 2);
            result.write(button, action + 4, eventLength - 4);
        }
        VectorAircraft.tag(movie, 34, result.toByteArray());
        installed++;
        return true;
    }

    void verify() throws IOException {
        if (installed != 4) throw new IOException("Missing menu shortcut button definitions");
    }
}
