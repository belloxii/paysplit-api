package com.paysplit.api.user;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.util.Iterator;
import javax.imageio.stream.ImageOutputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ProfilePhotoStorageService {
    private static final long MAX_UPLOAD_BYTES = 5L * 1024 * 1024;
    private static final int MAX_DIMENSION = 4096;
    private static final int OUTPUT_SIZE = 256;
    private final Path directory;

    public ProfilePhotoStorageService(
            @Value("${app.profile-photos.directory:./uploads/profile-photos}") String directory) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
    }

    public String store(MultipartFile upload) {
        if (upload == null || upload.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an image to upload.");
        }
        if (upload.getSize() > MAX_UPLOAD_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Choose an image smaller than 5 MB.");
        }
        String contentType = upload.getContentType();
        if (contentType == null || !(contentType.equalsIgnoreCase("image/jpeg")
                || contentType.equalsIgnoreCase("image/png"))) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Upload a JPEG or PNG image.");
        }

        try {
            byte[] original = upload.getBytes();
            BufferedImage source;
            try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(original))) {
                Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The uploaded file is not a valid image.");
                }
                ImageReader reader = readers.next();
                try {
                    reader.setInput(input, true, true);
                    int width = reader.getWidth(0);
                    int height = reader.getHeight(0);
                    if (width < 1 || height < 1 || width > MAX_DIMENSION || height > MAX_DIMENSION
                            || (long) width * height > 16_000_000L) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                                "The image is invalid or its dimensions are too large.");
                    }
                    source = reader.read(0);
                } finally {
                    reader.dispose();
                }
            }
            if (source == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The uploaded file is not a valid image.");
            }

            BufferedImage square = centerCrop(source);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            writeCompressedJpeg(square, output);
            Files.createDirectories(directory);
            String filename = UUID.randomUUID() + ".jpg";
            Path destination = directory.resolve(filename).normalize();
            if (!destination.startsWith(directory)) {
                throw new IOException("Invalid profile photo destination.");
            }
            Files.write(destination, output.toByteArray());
            return filename;
        } catch (ResponseStatusException error) {
            throw error;
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The image could not be processed. Try another JPEG or PNG image.", error);
        }
    }

    public byte[] read(String filename) {
        if (filename == null || !filename.matches("[a-f0-9-]{36}\\.jpg")) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Profile photo not found.");
        }
        try {
            Path file = directory.resolve(filename).normalize();
            if (!file.startsWith(directory) || !Files.isRegularFile(file)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Profile photo not found.");
            }
            return Files.readAllBytes(file);
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Profile photo not found.", error);
        }
    }

    public void delete(String filename) {
        if (filename == null || !filename.matches("[a-f0-9-]{36}\\.jpg")) return;
        try {
            Path file = directory.resolve(filename).normalize();
            if (file.startsWith(directory)) Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // A failed cleanup must not make a successfully saved profile photo unavailable.
        }
    }

    private BufferedImage centerCrop(BufferedImage source) {
        int side = Math.min(source.getWidth(), source.getHeight());
        int x = (source.getWidth() - side) / 2;
        int y = (source.getHeight() - side) / 2;
        BufferedImage result = new BufferedImage(OUTPUT_SIZE, OUTPUT_SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = result.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.drawImage(source, 0, 0, OUTPUT_SIZE, OUTPUT_SIZE,
                x, y, x + side, y + side, null);
        graphics.dispose();
        return result;
    }

    private void writeCompressedJpeg(BufferedImage image, ByteArrayOutputStream output) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(output)) {
            writer.setOutput(stream);
            ImageWriteParam params = writer.getDefaultWriteParam();
            params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            params.setCompressionQuality(0.62f);
            writer.write(null, new IIOImage(image, null, null), params);
        } finally {
            writer.dispose();
        }
    }
}
