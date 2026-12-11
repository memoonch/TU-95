import com.jpexs.decompiler.flash.SWF;
import com.jpexs.decompiler.flash.tags.DefineSpriteTag;
import com.jpexs.decompiler.flash.tags.Tag;
import com.jpexs.decompiler.flash.tags.base.CharacterModifier;
import com.jpexs.decompiler.flash.tags.base.CharacterTag;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** Optimizes the distributable SWF. Source art and intermediate builds stay lossless. */
class OptimizeSwf {
    private static final Set<Integer> BITMAP_CODES = Set.of(6, 20, 21, 35, 36, 90);
    // These assets are photographic textures or rendered aircraft without text.
    private static final Set<Integer> PHOTO_TEXTURES = Set.of(80, 81, 272, 2492, 2495, 2510,
        2511, 2512, 2517, 2531, 2539, 2552, 2569, 2885, 2902);

    private static boolean isBitmap(int code) {
        return BITMAP_CODES.contains(code);
    }

    private static boolean isAircraftArt(int id) {
        return (id >= 2400 && id <= 2472) || (id >= 2911 && id < 2950);
    }

    private static Map<Integer, Integer> sharedAircraftBitmaps(List<InstallAirportImage.Tag> tags)
            throws Exception {
        var hash = MessageDigest.getInstance("SHA-256");
        var first = new HashMap<String, Integer>();
        var aliases = new HashMap<Integer, Integer>();
        for (var tag : tags) {
            if (tag.code() != 36 || !isAircraftArt(tag.id())) continue;
            hash.update(tag.body(), 2, tag.body().length - 2);
            String key = HexFormat.of().formatHex(hash.digest());
            Integer original = first.putIfAbsent(key, tag.id());
            if (original != null) aliases.put(tag.id(), original);
        }
        return aliases;
    }

    private static void shareAircraftFill(InstallAirportImage.Tag tag, Map<Integer, Integer> aliases,
                                          Map<Integer, byte[]> edits) {
        if (tag.code() != 32) return;
        int id = tag.id();
        if (!(id >= 285 && id <= 429 && id % 2 == 1)
                && !(id >= 704 && id <= 781)) return;
        byte[] shape = tag.body();
        int fill = 2 + VectorAircraft.rectLength(shape[2]);
        // The generated poses each have a single clipped bitmap fill.
        if (shape[fill] != 1 || shape[fill + 1] != 0x41) return;
        Integer shared = aliases.get(VectorAircraft.u16(shape, fill + 2));
        if (shared == null) return;
        byte[] changed = shape.clone();
        changed[fill + 2] = shared.byteValue();
        changed[fill + 3] = (byte)(shared >>> 8);
        edits.put(id, changed);
    }

    private static BufferedImage readArgb(byte[] body) throws IOException {
        int width = VectorAircraft.u16(body, 3);
        int height = VectorAircraft.u16(body, 5);
        int byteCount = Math.multiplyExact(Math.multiplyExact(width, height), 4);
        byte[] pixels;
        try (var input = new InflaterInputStream(new ByteArrayInputStream(body, 7, body.length - 7))) {
            pixels = input.readNBytes(byteCount);
            if (pixels.length != byteCount || input.read() != -1) throw new IOException("Invalid bitmap data");
        }
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int[] row = new int[width];
        for (int y = 0, offset = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int alpha = pixels[offset++] & 255;
                int rgb = alpha << 24;
                for (int shift = 16; shift >= 0; shift -= 8) {
                    int premultiplied = pixels[offset++] & 255;
                    if (alpha != 0) rgb |= Math.min(255, (premultiplied * 255 + alpha / 2) / alpha) << shift;
                }
                row[x] = rgb;
            }
            image.setRGB(0, y, width, 1, row, 0, width);
        }
        return image;
    }

    private static void collectReferences(Iterable<Tag> tags, SWF swf, Set<Integer> references) {
        for (var tag : tags) {
            tag.getNeededCharacters(references, new HashSet<String>(), swf);
            if (tag instanceof DefineSpriteTag sprite) collectReferences(sprite.getTags(), swf, references);
        }
    }

    private record AssetTag(int code, int characterId) {}

    private static Set<AssetTag> unusedAssets(byte[] header, byte[] movie, int start,
            List<InstallAirportImage.Tag> tags, Map<Integer, byte[]> edits) throws Exception {
        var staged = new ByteArrayOutputStream();
        staged.write(movie, 0, start);
        for (var tag : tags) {
            if (tag.code() == 32 && edits.containsKey(tag.id())) {
                VectorAircraft.tag(staged, 32, edits.get(tag.id()));
            } else {
                staged.write(tag.encoded());
            }
        }
        var uncompressed = new ByteArrayOutputStream();
        uncompressed.write(new byte[]{'F', 'W', 'S', header[3]});
        VectorAircraft.little(uncompressed, staged.size() + 8, 4);
        staged.writeTo(uncompressed);
        var swf = new SWF(new ByteArrayInputStream(uncompressed.toByteArray()), false);
        var assets = new HashSet<AssetTag>();
        var dependencies = new HashMap<Integer, Set<Integer>>();
        var live = new HashSet<Integer>();
        for (Tag tag : swf.getTags()) {
            int id;
            if (tag instanceof CharacterTag definition) {
                id = definition.getCharacterId();
            } else if (tag instanceof CharacterModifier modifier) {
                id = modifier.getCharacterId();
            } else {
                // Keep dependencies of timeline tags and exported linkage symbols.
                // AVM1 can attach exported clips and sounds by name at runtime.
                collectReferences(List.of(tag), swf, live);
                continue;
            }
            assets.add(new AssetTag(tag.getId(), id));
            collectReferences(List.of(tag), swf, dependencies.computeIfAbsent(id, key -> new HashSet<>()));
        }

        var queue = new ArrayDeque<>(live);
        while (!queue.isEmpty()) {
            for (int dependency : dependencies.getOrDefault(queue.removeFirst(), Set.of())) {
                if (live.add(dependency)) queue.addLast(dependency);
            }
        }
        assets.removeIf(asset -> live.contains(asset.characterId()));
        return assets;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Usage: OptimizeSwf input.swf output.swf");
        var input = Path.of(args[0]);
        var output = Path.of(args[1]).toAbsolutePath();
        byte[] source = Files.readAllBytes(input);
        if (source[0] != 'C' || source[1] != 'W' || source[2] != 'S') throw new IOException("Expected a CWS file");
        byte[] movie;
        try (var inflated = new InflaterInputStream(new ByteArrayInputStream(source, 8, source.length - 8))) {
            movie = inflated.readAllBytes();
        }
        int start = VectorAircraft.rectLength(movie[0]) + 4;
        var tags = InstallAirportImage.readTags(movie, start);
        var aliases = sharedAircraftBitmaps(tags);
        var edits = new HashMap<Integer, byte[]>();
        for (var tag : tags) shareAircraftFill(tag, aliases, edits);

        var unused = unusedAssets(source, movie, start, tags, edits);

        var result = new ByteArrayOutputStream();
        result.write(movie, 0, start);
        int removed = 0;
        int removedBitmaps = 0;
        int converted = 0;
        for (var tag : tags) {
            int id = tag.id();
            if (unused.contains(new AssetTag(tag.code(), id))) {
                removed++;
                if (isBitmap(tag.code())) removedBitmaps++;
                continue;
            }
            if (tag.code() == 32 && edits.containsKey(id)) {
                VectorAircraft.tag(result, 32, edits.get(id));
                continue;
            }
            if (tag.code() == 36 && tag.body()[2] == 5 && tag.body().length >= 48_000
                    && (PHOTO_TEXTURES.contains(id) || isAircraftArt(id))) {
                var jpeg = new ByteArrayOutputStream();
                VectorAircraft.jpegAlphaBitmapTag(jpeg, id, readArgb(tag.body()), .94f);
                if (jpeg.size() < tag.encoded().length) {
                    jpeg.writeTo(result);
                    converted++;
                    continue;
                }
            }
            result.write(tag.encoded());
        }

        var packed = new ByteArrayOutputStream();
        packed.write(source, 0, 4);
        VectorAircraft.little(packed, result.size() + 8, 4);
        var deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try (var compressed = new DeflaterOutputStream(packed, deflater)) {
            result.writeTo(compressed);
        } finally {
            deflater.end();
        }
        var temporary = Files.createTempFile(output.getParent(), "tu95-optimized-", ".swf");
        try {
            Files.write(temporary, packed.toByteArray());
            Files.move(temporary, output, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
        System.out.printf("Removed %d unused asset tags (%d bitmaps), shared %d pose fills and compressed %d textures.%n",
            removed, removedBitmaps, edits.size(), converted);
        System.out.printf("%,d bytes → %,d bytes%n", source.length, packed.size());
    }
}
