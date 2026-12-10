import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.zip.DeflaterOutputStream;
import javax.imageio.ImageIO;

final class FirstHdRoll {
    private static final int FIRST_SHAPE_ID = 100;
    private static final int FRAMES = 74;
    private static final int DISPLAY_WIDTH = 137;
    private static final int AXIS_Y = 104;

    public static void main(String[] args) throws IOException {
        Files.write(Path.of("reference", "first-hd-roll-review.swf"), build());
    }

    static java.awt.image.BufferedImage[] poses() throws IOException {
        var artwork = Path.of("assets", "aircraft");
        var upright = ImageIO.read(artwork.resolve("tu95-supplied-side.png").toFile());
        var inverted = ImageIO.read(artwork.resolve("tu95-roll-inverted.png").toFile());
        var keys = ImageIO.read(artwork.resolve("tu95-roll-key-poses.png").toFile());
        var intermediate = ImageIO.read(artwork.resolve("tu95-roll-intermediate.png").toFile());
        var poses = new java.awt.image.BufferedImage[12];
        int half = keys.getHeight() / 2, w = intermediate.getWidth() / 4, h = intermediate.getHeight() / 2;
        poses[0] = upright;
        poses[3] = keys.getSubimage(0, 0, keys.getWidth(), half);
        poses[6] = inverted;
        poses[9] = keys.getSubimage(0, half, keys.getWidth(), half);
        for (int i = 0; i < 8; i++) {
            poses[1 + i + i / 2] = intermediate.getSubimage(i % 4 * w, i / 4 * h, w, h);
        }
        return poses;
    }

    static byte[] build() throws IOException {
        var poses = poses();
        var movie = new ByteArrayOutputStream();
        movie.write(ReviewGeneratedRoll.rect(0, 0, 5000, 4000));
        VectorAircraft.little(movie, 24 * 256, 2);
        VectorAircraft.little(movie, FRAMES, 2);
        byte[] background = {0x26, 0x3c, 0x50};
        VectorAircraft.tag(movie, 9, background);
        for (int i = 0; i < poses.length; i++) {
            var bounds = VectorAircraft.visibleBounds(poses[i]);
            var sprite = poses[i].getSubimage(bounds.left(), bounds.top(), bounds.width(), bounds.height());
            double scale = DISPLAY_WIDTH / (double)sprite.getWidth();
            int y = (int)Math.round(AXIS_Y - ReviewGeneratedRoll.fuselageAxis(sprite) * scale);
            int height = (int)Math.ceil(sprite.getHeight() * scale);
            var target = new VectorAircraft.Bounds(49, y, 49 + DISPLAY_WIDTH, y + height);
            VectorAircraft.bitmapTag(movie, 1 + i, sprite);
            VectorAircraft.tag(movie, 32, ReviewGeneratedRoll.shape(FIRST_SHAPE_ID + i, 1 + i, sprite.getWidth(), target));
        }
        for (int i = 0; i < poses.length; i++) {
            var placement = new ByteArrayOutputStream();
            placement.write(i == 0 ? 6 : 3);
            VectorAircraft.little(placement, 1, 2);
            VectorAircraft.little(placement, FIRST_SHAPE_ID + i, 2);
            if (i == 0) placement.write(0);
            VectorAircraft.tag(movie, 26, placement.toByteArray());
            int duration = (i + 1) * FRAMES / poses.length - i * FRAMES / poses.length;
            for (int f = 0; f < duration; f++) VectorAircraft.little(movie, 1 << 6, 2);
        }
        VectorAircraft.little(movie, 0, 2);
        var result = new ByteArrayOutputStream();
        result.write(new byte[]{'C', 'W', 'S', 9});
        VectorAircraft.little(result, movie.size() + 8, 4);
        try (var compressed = new DeflaterOutputStream(result)) {
            movie.writeTo(compressed);
        }
        return result.toByteArray();
    }
}
