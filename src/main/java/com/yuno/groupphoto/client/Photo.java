package com.yuno.groupphoto.client;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.IntBuffer;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import javax.imageio.ImageIO;
import javax.imageio.stream.FileImageOutputStream;

/** One RGB image, populated bottom-up directly in its final backing array. */
final class Photo {
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss");
    private final BufferedImage image;
    private final String name;

    Photo(int width, int height, LocalDateTime taken) {
        image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        name = FORMAT.format(taken);
    }

    void readRows(IntBuffer source, int y, int rows) {
        int[] rgb = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        int width = image.getWidth();
        for (int row = 0; row < rows; row++) {
            source.get(rgb, (image.getHeight() - 1 - y - row) * width, width);
        }
    }

    Path write(Path directory) throws IOException {
        Files.createDirectories(directory);
        for (int i = 1; ; i++) {
            Path file = directory.resolve(name + (i == 1 ? "" : "_" + i) + ".png");
            try {
                Files.createFile(file);
            } catch (FileAlreadyExistsException collision) {
                continue;
            }
            boolean complete = false;
            try {
                try (FileImageOutputStream output = new FileImageOutputStream(file.toFile())) {
                    if (!ImageIO.write(image, "png", output)) throw new IOException("PNG encoder unavailable");
                }
                complete = true;
                return file;
            } finally {
                if (!complete) Files.deleteIfExists(file);
            }
        }
    }
}
