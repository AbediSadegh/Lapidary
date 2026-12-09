package dev.lapidary.ui;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Packs PNG images into the icon files the installers need: {@code .ico} for Windows and
 * {@code .icns} for macOS. Both formats can hold PNG data directly, so no other conversion is needed.
 */
final class IconFiles {

    /** One square PNG image. */
    record Png(int size, byte[] data) {
    }

    private IconFiles() {
    }

    /** A Windows icon holding every image; sizes must be 1 to 256. */
    static byte[] ico(List<Png> images) {
        int header = 6 + 16 * images.size();
        int total = header + images.stream().mapToInt(p -> p.data().length).sum();
        ByteBuffer out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        out.putShort((short) 0); // reserved
        out.putShort((short) 1); // 1 = icon
        out.putShort((short) images.size());
        int offset = header;
        for (Png image : images) {
            if (image.size() < 1 || image.size() > 256) {
                throw new IllegalArgumentException("An .ico image must be 1 to 256 pixels, not " + image.size());
            }
            out.put((byte) (image.size() == 256 ? 0 : image.size())); // 0 stands for 256
            out.put((byte) (image.size() == 256 ? 0 : image.size()));
            out.put((byte) 0); // no palette
            out.put((byte) 0);
            out.putShort((short) 1); // colour planes
            out.putShort((short) 32); // bits per pixel
            out.putInt(image.data().length);
            out.putInt(offset);
            offset += image.data().length;
        }
        images.forEach(image -> out.put(image.data()));
        return out.array();
    }

    /** A macOS icon; each image must be one of the sizes macOS defines a PNG slot for. */
    static byte[] icns(List<Png> images) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (Png image : images) {
            String type = switch (image.size()) {
                case 16 -> "icp4";
                case 32 -> "icp5";
                case 64 -> "icp6";
                case 128 -> "ic07";
                case 256 -> "ic08";
                case 512 -> "ic09";
                case 1024 -> "ic10";
                default -> throw new IllegalArgumentException("No .icns slot for " + image.size() + " pixels");
            };
            body.writeBytes(type.getBytes(StandardCharsets.US_ASCII));
            body.writeBytes(bigEndian(8 + image.data().length));
            body.writeBytes(image.data());
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("icns".getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(bigEndian(8 + body.size()));
        out.writeBytes(body.toByteArray());
        return out.toByteArray();
    }

    private static byte[] bigEndian(int value) {
        return ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(value).array();
    }
}
