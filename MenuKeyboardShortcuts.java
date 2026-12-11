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
        byte[] originalAction = java.util.Arrays.copyOfRange(button, action + 4, button.length);
        byte[] handler = tag.id() == PAUSE ? originalAction : whenWipeIsIdle(originalAction, tag.id() == START);
        int eventLength = handler.length + 4;
        VectorAircraft.little(result, eventLength, 2);
        VectorAircraft.little(result, 8, 2);
        result.write(handler);
        for (int i = 0; i < keys.length; i++) {
            VectorAircraft.little(result, i + 1 == keys.length ? 0 : eventLength, 2);
            // CondKeyPress occupies the top seven bits of the second condition byte.
            VectorAircraft.little(result, keys[i] << 9, 2);
            result.write(handler);
        }
        VectorAircraft.tag(movie, 34, result.toByteArray());
        installed++;
        return true;
    }

    private static byte[] whenWipeIsIdle(byte[] originalAction, boolean startsGame) throws IOException {
        var action = new ByteArrayOutputStream();
        AirportDistanceHud.push(action, "wipeFrame");
        AirportDistanceHud.coordinate(action, "bb", "_currentframe");
        action.write(0x3c); // DefineLocal
        // The original wipe stops on these frames. Frames 2–60 cover the outgoing
        // screen and 62–99 reveal the next one, which may already contain buttons.
        for (int idleFrame : new int[]{1, 100, 101}) {
            AirportDistanceHud.push(action, "wipeFrame");
            action.write(0x1c); // GetVariable
            AirportDistanceHud.push(action, idleFrame);
            action.write(0x49); // Equals2
            if (idleFrame != 1) action.write(0x11); // Or
        }
        action.write(new byte[]{(byte) 0x9d, 2, 0, 1, 0, 0}); // On an idle frame, skip End.
        if (startsGame) {
            AirportDistanceHud.push(action, "_root");
            action.write(0x1c); // GetVariable
            AirportDistanceHud.push(action, MainMenuVersion.INSTANCE);
            action.write(0x4e); // GetMember
            AirportDistanceHud.push(action, "_visible", 0);
            action.write(0x4f); // SetMember before starting the wipe.
        }
        action.write(originalAction);
        return action.toByteArray();
    }

    void verify() throws IOException {
        if (installed != 4) throw new IOException("Missing menu shortcut button definitions");
    }
}
