import java.awt.AlphaComposite;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.zip.InflaterInputStream;
import javax.imageio.ImageIO;

final class OriginalSideArtwork {
    private static final int DENSITY = 3;
    private static final int FIRST_PROPELLER_BITMAP = 3300;
    private static final int FIRST_PROPELLER_SHAPE = 3500;
    private static final int FLAP_DEMO_PLANE = 504;
    private static final double VIEWPORT_STRETCH = (960.0 / 670) / (540.0 / 450);
    // The supplied propeller tips extend below the fuselage and wheel mounts.
    private static final double FUSELAGE_BELLY = 0.89;
    private final BufferedImage art;
    private final BufferedImage[] propellerPoses;
    private final VectorAircraft.Bounds artBounds;
    private final HashMap<Integer, byte[]> originals = new HashMap<>();
    private final HashMap<VectorAircraft.Slot, Integer> fitted = new HashMap<>();
    private int frames;
    private int alternateFrames;
    private int tumbleFrames;
    private int nextBitmap = FIRST_PROPELLER_BITMAP;
    private int nextShape = FIRST_PROPELLER_SHAPE;
    private final BufferedImage[] tumbleViews;

    OriginalSideArtwork(List<InstallAirportImage.Tag> tags) throws IOException {
        art = ImageIO.read(Path.of("assets/aircraft/tu95-supplied-side.png").toFile());
        if (art == null || !art.getColorModel().hasAlpha()) throw new IOException("Expected transparent side art");
        artBounds = VectorAircraft.visibleBounds(art);
        propellerPoses = animatePropellers(art);
        tumbleViews = FirstHdRoll.poses();
        for (var tag : tags) if (tag.code() == 35) originals.put(tag.id(), tag.body());
    }

    private static BufferedImage[] animatePropellers(BufferedImage source) {
        // Four coaxial blade columns in the approved side-view image.
        int[] hubs = {1413, 1434, 1606, 1628};
        int center = 558;
        int top = 460;
        int bottom = 659;
        var clean = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        var base = clean.createGraphics();
        base.drawImage(source, 0, 0, null);
        base.dispose();
        for (int engine = 0; engine < hubs.length; engine += 2) {
            int left = hubs[engine] - 12;
            int right = hubs[engine + 1] + 12;
            for (int y = top; y < bottom; y++) {
                if (y >= 545 && y <= 572) continue; // Keep the spinner and shaft.
                int a = source.getRGB(left, y);
                int b = source.getRGB(right, y);
                for (int x = left + 1; x < right; x++) {
                    int pixel = 0;
                    for (int shift = 0; shift <= 24; shift += 8) {
                        int value = (VectorAircraft.channel(a, shift) * (right - x)
                            + VectorAircraft.channel(b, shift) * (x - left)) / (right - left);
                        pixel |= value << shift;
                    }
                    clean.setRGB(x, y, pixel);
                }
            }
        }
        double[] projection = {1.0, .82, .54, .73};
        var poses = new BufferedImage[projection.length];
        for (int phase = 0; phase < poses.length; phase++) {
            var pose = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
            var graphics = pose.createGraphics();
            graphics.drawImage(clean, 0, 0, null);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setComposite(AlphaComposite.SrcOver.derive(.87f));
            for (int i = 0; i < hubs.length; i++) {
                int x = hubs[i];
                double reach = projection[(phase + (i % 2) * 2 + i / 2) % poses.length];
                var blade = (java.awt.Graphics2D) graphics.create();
                blade.translate(x, center);
                blade.shear((phase % 2 == 0 ? 1 : -1) * (i % 2 == 0 ? .047 : -.047), 0);
                blade.scale(1, reach);
                blade.translate(-x, -center);
                var outline = new Path2D.Double();
                outline.moveTo(x, top);
                outline.curveTo(x + 7, top, x + 11, 529, x + 5, 547);
                outline.lineTo(x - 6, 547);
                outline.curveTo(x - 11, 529, x - 6, top, x, top);
                outline.closePath();
                outline.moveTo(x - 4, 569);
                outline.lineTo(x + 5, 569);
                outline.curveTo(x + 11, 596, x + 7, bottom, x, bottom);
                outline.curveTo(x - 7, bottom, x - 11, 596, x - 4, 569);
                outline.closePath();
                blade.clip(outline);
                blade.drawImage(source, 0, 0, null);
                blade.dispose();
            }
            graphics.dispose();
            poses[phase] = pose;
        }
        return poses;
    }

    private static BufferedImage mask(byte[] original) throws IOException {
        if (original == null) throw new IOException("Missing original side bitmap");
        int jpegSize = VectorAircraft.u32(original, 2);
        var jpeg = ImageIO.read(new ByteArrayInputStream(original, 6, jpegSize));
        int width = jpeg.getWidth(), height = jpeg.getHeight();
        var mask = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        try (var alpha = new InflaterInputStream(new ByteArrayInputStream(original, 6 + jpegSize,
                original.length - 6 - jpegSize))) {
            byte[] levels = alpha.readNBytes(width * height);
            if (levels.length != width * height) throw new IOException("Incomplete side bitmap mask");
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) mask.setRGB(x, y, (levels[y * width + x] & 255) << 24);
            }
        }
        return mask;
    }

    boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag tag) throws IOException {
        boolean alternate = tag.id() >= 763 && tag.id() <= 781 && (tag.id() & 1) == 1;
        boolean tumble = tag.id() >= 704 && tag.id() <= 760 && (tag.id() & 1) == 0;
        if (tag.code() != 2 || (!alternate && !tumble && tag.id() != FLAP_DEMO_PLANE && (tag.id() < 570 || tag.id() > 665))) {
            return false;
        }
        byte[] shape = tag.body().clone();
        int fill = 2 + VectorAircraft.rectLength(shape[2]);
        if (shape[fill] != 1 || (shape[fill + 1] & 0xfc) != 0x40) {
            throw new IOException("Unexpected original side-view fill " + tag.id());
        }
        var original = mask(originals.get(VectorAircraft.u16(shape, fill + 2)));
        if (tumble) {
            int pose = (tag.id() - 704) / 2;
            int bitmap = 3140 + pose;
            VectorAircraft.bitmapTag(movie, bitmap, AlternateAircraftArt.fitApprovedTumble(original, pose, tumbleViews));
            writeShape(movie, tag, shape, fill, bitmap);
            tumbleFrames++;
            return true;
        }
        if (alternate) {
            int bitmap = nextBitmap;
            for (var pose : propellerPoses) {
                VectorAircraft.bitmapTag(movie, nextBitmap++,
                    AlternateAircraftArt.fitPose(original, pose, artBounds, VIEWPORT_STRETCH));
            }
            writePropellerClip(movie, tag, shape, fill, bitmap);
            alternateFrames++;
            return true;
        }
        var slot = new VectorAircraft.Slot(original.getWidth(), original.getHeight(), VectorAircraft.visibleBounds(original));
        Integer bitmap = fitted.get(slot);
        if (bitmap == null) {
            bitmap = nextBitmap;
            var bounds = slot.bounds();
            int height = (int)Math.round(bounds.width() * (double)artBounds.height()
                / artBounds.width() * VIEWPORT_STRETCH);
            int top = bounds.bottom() - (int)Math.round(height * FUSELAGE_BELLY);
            var aligned = new VectorAircraft.Slot(slot.width(), slot.height(),
                new VectorAircraft.Bounds(bounds.left(), top, bounds.right(), top + height));
            if (tag.id() == FLAP_DEMO_PLANE) {
                VectorAircraft.bitmapTag(movie, nextBitmap++, VectorAircraft.fitBitmap(art, artBounds, aligned, DENSITY));
            } else {
                for (var pose : propellerPoses) {
                    VectorAircraft.bitmapTag(movie, nextBitmap++, VectorAircraft.fitBitmap(pose, artBounds, aligned, DENSITY));
                }
                fitted.put(slot, bitmap);
            }
        }
        if (tag.id() == FLAP_DEMO_PLANE) {
            writeShape(movie, tag, shape, fill, bitmap);
        } else {
            writePropellerClip(movie, tag, shape, fill, bitmap);
        }
        frames++;
        return true;
    }

    private void writePropellerClip(ByteArrayOutputStream movie, InstallAirportImage.Tag tag,
                                    byte[] shape, int fill, int bitmap) throws IOException {
        var clip = new ByteArrayOutputStream();
        VectorAircraft.little(clip, tag.id(), 2);
        VectorAircraft.little(clip, propellerPoses.length, 2);
        int offset = tag.id() / 2 % propellerPoses.length;
        for (int phase = 0; phase < propellerPoses.length; phase++) {
            int id = nextShape++;
            shape[0] = (byte) id;
            shape[1] = (byte) (id >>> 8);
            writeShape(movie, tag, shape.clone(), fill, bitmap + (phase + offset) % propellerPoses.length);
            if (phase != 0) VectorAircraft.tag(clip, 28, new byte[]{1, 0});
            InstallAirportImage.place(clip, id, 1, 0, 0);
            VectorAircraft.tag(clip, 1, new byte[0]);
        }
        VectorAircraft.tag(clip, 0, new byte[0]);
        VectorAircraft.tag(movie, 39, clip.toByteArray());
    }

    private static void writeShape(ByteArrayOutputStream movie, InstallAirportImage.Tag tag,
                                   byte[] shape, int fill, int bitmap) throws IOException {
        shape[fill + 1] &= ~2;
        shape[fill + 2] = (byte)bitmap;
        shape[fill + 3] = (byte)(bitmap >>> 8);
        VectorAircraft.scaleBitmapMatrix(shape, fill + 4, DENSITY);
        VectorAircraft.tag(movie, tag.code(), shape);
    }

    void verify() throws IOException {
        if (tumbleFrames != 29) throw new IOException("Missing tumble flight poses");
        if (alternateFrames != 10) throw new IOException("Missing alternate flight poses");
        if (frames != 49) throw new IOException("Missing aircraft side-view frames or flap demo artwork");
    }
}
