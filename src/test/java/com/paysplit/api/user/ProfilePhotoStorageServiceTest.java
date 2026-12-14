package com.paysplit.api.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

class ProfilePhotoStorageServiceTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void cropsAndCompressesUploadedPngIntoSmallSquareJpeg() throws Exception {
        BufferedImage source = new BufferedImage(1600, 900, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream input = new ByteArrayOutputStream();
        ImageIO.write(source, "png", input);
        ProfilePhotoStorageService storage = new ProfilePhotoStorageService(temporaryDirectory.toString());

        String filename = storage.store(new MockMultipartFile(
                "file", "original.png", "image/png", input.toByteArray()));

        Path saved = temporaryDirectory.resolve(filename);
        assertTrue(Files.isRegularFile(saved));
        assertTrue(filename.endsWith(".jpg"));
        BufferedImage result = ImageIO.read(saved.toFile());
        assertEquals(256, result.getWidth());
        assertEquals(256, result.getHeight());
        assertTrue(Files.size(saved) < input.size());
    }
}
