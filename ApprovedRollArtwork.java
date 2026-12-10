import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import javax.imageio.ImageIO;

final class ApprovedRollArtwork {
    private static final int ROLL_SPRITE = 430;
    private static final int FIRST_BITMAP = 3800;
    private static final int FRAME_COUNT = 48;
    private static final int CELL_WIDTH = 411;
    private static final int CELL_HEIGHT = 420;
    private static final VectorAircraft.Bounds DISPLAY = new VectorAircraft.Bounds(49, 34, 186, 174);

    private final HashMap<Integer, Integer> poses = new HashMap<>();
    private final BufferedImage sheet;
    private int installed;
    private boolean shortenedTimeline;

    ApprovedRollArtwork(List<InstallAirportImage.Tag> originalTags) throws IOException {
        sheet = ImageIO.read(Path.of("assets/aircraft/tu95-supplied-roll.png").toFile());
        if (sheet == null || sheet.getWidth() != 8 * CELL_WIDTH || sheet.getHeight() != 6 * CELL_HEIGHT) {
            throw new IOException("Expected an 8 × 6 sheet of registered roll poses");
        }
        var roll = originalTags.stream().filter(tag -> tag.code() == 39 && tag.id() == ROLL_SPRITE)
            .findFirst().orElseThrow(() -> new IOException("Missing original roll sprite"));
        // Count the closing upright frame before the original timeline's final action.
        int frames = VectorAircraft.u16(roll.body(), 2) - 2;
        int frame = 0;
        for (var placement : InstallAirportImage.readTags(roll.body(), 4)) {
            if (placement.code() == 1) frame++;
            if (placement.code() == 26 && (placement.body()[0] & 2) != 0) {
                int id = VectorAircraft.u16(placement.body(), 3);
                poses.put(id, Math.round(frame * (float) FRAME_COUNT / frames) % FRAME_COUNT);
            }
        }
        if (poses.size() != 73 || poses.values().stream().distinct().count() != FRAME_COUNT) {
            throw new IOException("Expected all 48 poses across the original 73 roll drawings");
        }
    }

    boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag tag) throws IOException {
        if (tag.code() == 39 && tag.id() == ROLL_SPRITE) {
            writeFasterTimeline(movie, tag);
            return true;
        }
        if (tag.code() != 2 || !poses.containsKey(tag.id())) return false;
        if (installed == 0) {
            for (int pose = 0; pose < FRAME_COUNT; pose++) {
                var image = sheet.getSubimage(pose % 8 * CELL_WIDTH, pose / 8 * CELL_HEIGHT,
                    CELL_WIDTH, CELL_HEIGHT);
                VectorAircraft.bitmapTag(movie, FIRST_BITMAP + pose, image);
            }
        }
        VectorAircraft.tag(movie, 32, ReviewGeneratedRoll.shape(tag.id(),
            FIRST_BITMAP + poses.get(tag.id()), CELL_WIDTH, DISPLAY));
        installed++;
        return true;
    }

    private void writeFasterTimeline(ByteArrayOutputStream movie, InstallAirportImage.Tag sprite) throws IOException {
        var timeline = new ByteArrayOutputStream();
        var records = new ByteArrayOutputStream();
        var shown = new HashSet<Integer>();
        boolean keepFrame = false;
        int frameCount = 0;
        int originalFrameCount = VectorAircraft.u16(sprite.body(), 2);
        int frame = 1;
        for (var tag : InstallAirportImage.readTags(sprite.body(), 4)) {
            if (tag.code() == 0) {
                timeline.write(tag.encoded());
                break;
            }
            records.write(tag.encoded());
            if (tag.code() == 26 && (tag.body()[0] & 2) != 0) {
                keepFrame |= shown.add(poses.get(VectorAircraft.u16(tag.body(), 3)));
            }
            if (tag.code() == 12 || frame >= originalFrameCount - 1) keepFrame = true;
            if (tag.code() == 1) {
                if (keepFrame) {
                    records.writeTo(timeline);
                    frameCount++;
                }
                records.reset();
                keepFrame = false;
                frame++;
            }
        }
        if (shown.size() != FRAME_COUNT || frameCount >= originalFrameCount) {
            throw new IOException("Could not remove duplicate roll poses");
        }
        var output = new ByteArrayOutputStream();
        VectorAircraft.little(output, ROLL_SPRITE, 2);
        VectorAircraft.little(output, frameCount, 2);
        timeline.writeTo(output);
        VectorAircraft.tag(movie, 39, output.toByteArray());
        shortenedTimeline = true;
    }

    void verify() throws IOException {
        if (installed != poses.size() || !shortenedTimeline) throw new IOException("Incomplete approved roll installation");
    }
}
