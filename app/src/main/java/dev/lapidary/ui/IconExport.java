package dev.lapidary.ui;

import javafx.application.Platform;
import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.stream.IntStream;

/**
 * Writes the icon files the installers use, from {@link AppIcon}: a PNG for Linux, an ICO for
 * Windows and an ICNS for macOS. Run with {@code ./gradlew icons} after changing the icon.
 */
public final class IconExport {

    private static final int[] WINDOWS_SIZES = {16, 24, 32, 48, 64, 128, 256};
    private static final int[] MAC_SIZES = {16, 32, 64, 128, 256, 512, 1024};
    private static final int LINUX_SIZE = 512;

    private IconExport() {
    }

    /** @param args the folder to write into, normally {@code src/packaging} */
    public static void main(String[] args) throws IOException, InterruptedException, ExecutionException {
        Path folder = Path.of(args.length > 0 ? args[0] : "src/packaging");
        CompletableFuture<List<IconFiles.Png>> rendered = new CompletableFuture<>();
        int[] sizes = IntStream.concat(IntStream.of(WINDOWS_SIZES), IntStream.of(MAC_SIZES)).distinct().sorted().toArray();
        Platform.startup(() -> {
            try {
                List<IconFiles.Png> pngs = new ArrayList<>();
                for (int size : sizes) {
                    pngs.add(new IconFiles.Png(size, png(AppIcon.image(size))));
                }
                rendered.complete(pngs);
            } catch (RuntimeException e) {
                rendered.completeExceptionally(e);
            }
        });
        List<IconFiles.Png> pngs = rendered.get();
        Platform.exit();

        Files.createDirectories(folder);
        Files.write(folder.resolve("lapidary.png"), pick(pngs, new int[] {LINUX_SIZE}).getFirst().data());
        Files.write(folder.resolve("lapidary.ico"), IconFiles.ico(pick(pngs, WINDOWS_SIZES)));
        Files.write(folder.resolve("lapidary.icns"), IconFiles.icns(pick(pngs, MAC_SIZES)));
        System.out.println("Icons written to " + folder.toAbsolutePath());
    }

    private static List<IconFiles.Png> pick(List<IconFiles.Png> all, int[] sizes) {
        return IntStream.of(sizes)
                .mapToObj(size -> all.stream().filter(p -> p.size() == size).findFirst().orElseThrow())
                .toList();
    }

    private static byte[] png(Image image) {
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        BufferedImage buffered = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        PixelReader reader = image.getPixelReader();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                buffered.setRGB(x, y, reader.getArgb(x, y));
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(buffered, "png", out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }
}
