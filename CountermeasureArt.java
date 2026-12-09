import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

final class CountermeasureArt {
    private static final int MISSILE_SHAPE = 113;
    private static final int MISSILE_BITMAP = 2880;
    private static final int FLARE_PLUMES = 265;
    private static final int SHARED_SMOKE = 101;
    private static final int SHARED_PARTICLE = 100;
    private static final int SHARED_SMOKE_SHAPE = 99;
    private static final int TRAIL_SPRITE = 2881;
    private static final int TRAIL_PARTICLE = 2882;
    private static final int TRAIL_SHAPE = 2883;
    private static final int TRAIL_BITMAP = 2884;
    private static final int LAUNCH_INSET_SHAPE = 954;
    private static final int LAUNCHER_SHAPE = 956;
    private static final int LAUNCH_INSET_BITMAP = 2885;
    private static final int LAUNCHER_BITMAP = 2886;
    private static final byte[] TRAIL_NAME = "missileVapor\0".getBytes(StandardCharsets.US_ASCII);
    private static final int MISSION_FOUR_FRAME = 26;
    private final byte[] originalFlare;
    private final InstallAirportImage.Tag originalSmoke;
    private final InstallAirportImage.Tag originalParticle;
    private final VectorAircraft.Bounds smokeBounds;
    private int updated;

    CountermeasureArt(Iterable<InstallAirportImage.Tag> original) throws IOException {
        byte[] flare = null;
        InstallAirportImage.Tag smoke = null;
        InstallAirportImage.Tag particle = null;
        VectorAircraft.Bounds bounds = null;
        for (var tag : original) {
            if (tag.code() == 39 && tag.id() == FLARE_PLUMES) {
                flare = tag.body();
            }
            if (tag.code() == 39 && tag.id() == SHARED_SMOKE) smoke = tag;
            if (tag.code() == 39 && tag.id() == SHARED_PARTICLE) particle = tag;
            if (tag.code() == 22 && tag.id() == SHARED_SMOKE_SHAPE) bounds = VectorAircraft.shapeBounds(tag.body());
        }
        if (flare == null || smoke == null || particle == null || bounds == null) {
            throw new IOException("Missing original flare or smoke animation");
        }
        originalFlare = flare;
        originalSmoke = smoke;
        originalParticle = particle;
        smokeBounds = bounds;
    }

    boolean install(ByteArrayOutputStream movie, InstallAirportImage.Tag tag, int frame) throws IOException {
        if (tag.code() == 36 && (tag.id() == MISSILE_BITMAP || tag.id() == TRAIL_BITMAP
                || tag.id() == LAUNCH_INSET_BITMAP || tag.id() == LAUNCHER_BITMAP)
                || tag.code() == 32 && tag.id() == TRAIL_SHAPE
                || tag.code() == 39 && (tag.id() == TRAIL_SPRITE || tag.id() == TRAIL_PARTICLE)) return true;
        if (tag.code() == 56 && tag.body().length == 4 + TRAIL_NAME.length
                && VectorAircraft.u16(tag.body(), 2) == TRAIL_SPRITE) return true;
        if (tag.code() == 39 && tag.id() == SHARED_SMOKE) {
            writeMissileTrail(movie);
            return false;
        }
        if ((tag.code() == 2 || tag.code() == 32) && tag.id() == MISSILE_SHAPE) {
            InstallAirportImage.putTexture(movie, MISSILE_SHAPE, MISSILE_BITMAP, missile(),
                VectorAircraft.shapeBounds(tag.body()));
        } else if ((tag.code() == 2 || tag.code() == 32) && tag.id() == LAUNCH_INSET_SHAPE) {
            InstallAirportImage.putTexture(movie, LAUNCH_INSET_SHAPE, LAUNCH_INSET_BITMAP,
                InstallAirportImage.effectArt("launch-inset"), VectorAircraft.shapeBounds(tag.body()));
        } else if ((tag.code() == 2 || tag.code() == 32) && tag.id() == LAUNCHER_SHAPE) {
            InstallAirportImage.putTexture(movie, LAUNCHER_SHAPE, LAUNCHER_BITMAP,
                InstallAirportImage.effectArt("missile-launcher"), VectorAircraft.shapeBounds(tag.body()));
        } else if (tag.code() == 39 && tag.id() == FLARE_PLUMES) {
            VectorAircraft.tag(movie, 39, flareTimeline());
        } else if (frame == MISSION_FOUR_FRAME && tag.code() == 70 && tag.body().length > 1320
                && VectorAircraft.u16(tag.body(), 2) == 139 && VectorAircraft.u16(tag.body(), 4) == 151) {
            VectorAircraft.tag(movie, 70, missileTrailPlacement(tag.body()));
        } else {
            return false;
        }
        updated++;
        return true;
    }

    private void writeMissileTrail(ByteArrayOutputStream movie) throws IOException {
        InstallAirportImage.putTexture(movie, TRAIL_SHAPE, TRAIL_BITMAP,
            InstallAirportImage.effectArt("missile-vapor"), smokeBounds);
        VectorAircraft.tag(movie, 39,
            replaceParticle(originalParticle.body(), TRAIL_PARTICLE, SHARED_SMOKE_SHAPE, TRAIL_SHAPE));
        VectorAircraft.tag(movie, 39, replaceParticle(InstallAirportImage.damageSmokeTimeline(originalSmoke),
            TRAIL_SPRITE, SHARED_PARTICLE, TRAIL_PARTICLE));
        var exported = new ByteArrayOutputStream();
        VectorAircraft.little(exported, 1, 2);
        VectorAircraft.little(exported, TRAIL_SPRITE, 2);
        exported.write(TRAIL_NAME);
        VectorAircraft.tag(movie, 56, exported.toByteArray());
    }

    private static byte[] replaceParticle(byte[] sprite, int id, int oldChild, int child) throws IOException {
        var result = new ByteArrayOutputStream();
        VectorAircraft.little(result, id, 2);
        result.write(sprite, 2, 2);
        int replaced = 0;
        for (var record : InstallAirportImage.readTags(sprite, 4)) {
            byte[] body = record.body();
            if (record.code() == 26 && body.length >= 5 && (body[0] & 2) != 0
                    && VectorAircraft.u16(body, 3) == oldChild) {
                body[3] = (byte) child;
                body[4] = (byte) (child >> 8);
                VectorAircraft.tag(result, 26, body);
                replaced++;
            } else {
                result.write(record.encoded());
            }
        }
        if (replaced != 1) throw new IOException("Missing original smoke particle reference");
        return result.toByteArray();
    }

    private static byte[] missileTrailPlacement(byte[] placement) throws IOException {
        // This clip action uses the same pool entry for both smoke sources. Append
        // a new entry and update only the library name in the missile's spawn call.
        int poolAction = 160;
        int poolEnd = 308;
        int missilePush = 1308;
        if (placement.length == 1456 + TRAIL_NAME.length
                && Arrays.equals(TRAIL_NAME, Arrays.copyOfRange(placement, poolEnd, poolEnd + TRAIL_NAME.length))) {
            return placement;
        }
        if (placement.length != 1456 || (placement[poolAction] & 255) != 0x88
                || VectorAircraft.u16(placement, poolAction + 1) != 145
                || VectorAircraft.u16(placement, poolAction + 3) != 23
                || !Arrays.equals(Arrays.copyOfRange(placement, missilePush, missilePush + 5),
                    new byte[]{(byte) 0x96, 9, 0, 8, 17})) {
            throw new IOException("Unexpected Mission 4 smoke action layout");
        }
        byte[] revised = new byte[placement.length + TRAIL_NAME.length];
        System.arraycopy(placement, 0, revised, 0, poolEnd);
        System.arraycopy(TRAIL_NAME, 0, revised, poolEnd, TRAIL_NAME.length);
        System.arraycopy(placement, poolEnd, revised, poolEnd + TRAIL_NAME.length, placement.length - poolEnd);
        revised[poolAction - 4] += (byte) TRAIL_NAME.length;
        revised[poolAction + 1] += (byte) TRAIL_NAME.length;
        revised[poolAction + 3] = 24;
        revised[missilePush + 4 + TRAIL_NAME.length] = 23;
        return revised;
    }

    private static BufferedImage missile() {
        var image = new BufferedImage(156, 56, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.scale(4, 4);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            var exhaust = new Path2D.Double();
            exhaust.moveTo(2.8, 7.2);
            exhaust.quadTo(10.5, 5.2, 15.1, 5.6);
            exhaust.lineTo(16, 8.2);
            exhaust.quadTo(8.5, 8.9, 2.8, 7.2);
            graphics.setPaint(new GradientPaint(3, 7, new Color(77, 178, 238, 0), 15, 7,
                new Color(118, 211, 249, 227)));
            graphics.fill(exhaust);
            graphics.setPaint(new GradientPaint(7, 7, new Color(152, 213, 249, 0), 14, 7,
                new Color(232, 250, 255, 247)));
            graphics.fill(new java.awt.geom.Ellipse2D.Double(7, 6.1, 9.5, 1.6));

            var frame = new Path2D.Double();
            frame.moveTo(14.3, 5.6);
            frame.lineTo(15.4, 3.8);
            frame.lineTo(17.2, 3.8);
            frame.lineTo(19.6, 5.4);
            frame.lineTo(25.1, 5.4);
            frame.lineTo(26, 4);
            frame.lineTo(27.8, 4);
            frame.lineTo(30, 5.4);
            frame.quadTo(34.2, 5.3, 35.9, 7);
            frame.quadTo(34.2, 8.6, 30, 8.6);
            frame.lineTo(28, 10);
            frame.lineTo(26.1, 10);
            frame.lineTo(25.1, 8.6);
            frame.lineTo(19.4, 8.6);
            frame.lineTo(17.4, 10.3);
            frame.lineTo(15.1, 10.3);
            frame.lineTo(14.3, 8.5);
            frame.closePath();
            graphics.setPaint(new GradientPaint(0, 4, new Color(163, 183, 193), 0, 10,
                new Color(56, 74, 86)));
            graphics.fill(frame);
            graphics.setStroke(new BasicStroke(0.45f));
            graphics.setColor(new Color(27, 44, 56));
            graphics.draw(frame);
            graphics.setClip(frame);
            graphics.setPaint(new GradientPaint(0, 5, new Color(174, 78, 65), 0, 9, new Color(92, 31, 30)));
            graphics.fillRect(31, 4, 6, 6);
            graphics.setColor(new Color(212, 226, 229, 174));
            graphics.drawLine(18, 6, 30, 6);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private byte[] flareTimeline() throws IOException {
        var timeline = new ByteArrayOutputStream();
        timeline.write(originalFlare, 0, 4);
        int edits = 0;
        for (var record : InstallAirportImage.readTags(originalFlare, 4)) {
            byte[] body = record.body();
            if (record.code() != 70 || (body[0] & 8) == 0) {
                timeline.write(record.encoded());
                continue;
            }
            int depth = VectorAircraft.u16(body, 2);
            if (depth != 1 && depth != 3 && depth != 5) {
                timeline.write(record.encoded());
                continue;
            }
            int color = flareColorOffset(body);
            if ((VectorAircraft.signedBits(body, color, 6) & 63) != 0x3a
                    || VectorAircraft.signedBits(body, color + 46, 10) <= 0) {
                timeline.write(record.encoded());
                continue;
            }
            int white = VectorAircraft.signedBits(body, color + 46, 10);
            // Keep the original bright-to-dim progression and alpha timeline while
            // replacing its pure-white wash with a warm pyrotechnic glow.
            for (int channel = 0; channel < 3; channel++) {
                VectorAircraft.setBits(body, color + 6 + 10 * channel, 10, 256 - Math.round(white * .12f));
            }
            VectorAircraft.setBits(body, color + 46, 10, Math.round(white * .18f));
            VectorAircraft.setBits(body, color + 56, 10, Math.round(white * .09f));
            VectorAircraft.setBits(body, color + 66, 10, Math.round(white * .04f));
            VectorAircraft.tag(timeline, record.code(), body);
            edits++;
        }
        if (edits == 0) throw new IOException("Missing flare color frames");
        return timeline.toByteArray();
    }

    private static int flareColorOffset(byte[] placement) throws IOException {
        if ((placement[1] & 8) != 0) throw new IOException("Unexpected flare placement class");
        int bit = ((placement[0] & 2) == 0 ? 4 : 6) * 8;
        if ((placement[0] & 4) == 0) return bit;
        for (int component = 0; component < 2; component++) {
            if (VectorAircraft.signedBits(placement, bit++, 1) != 0) {
                int width = VectorAircraft.signedBits(placement, bit, 5) & 31;
                bit += 5 + 2 * width;
            }
        }
        int width = VectorAircraft.signedBits(placement, bit, 5) & 31;
        return ((bit + 5 + 2 * width + 7) / 8) * 8;
    }

    void verify() throws IOException {
        if (updated != 5) throw new IOException("Missing Mission 4 countermeasure or launch artwork");
    }
}
