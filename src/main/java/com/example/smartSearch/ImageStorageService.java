package com.example.smartSearch;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ImageStorageService {
    private static final long MAX_IMAGE_PIXELS = 40_000_000L;

    private final Path storageDirectory;

    public ImageStorageService(@Value("${smartsearch.upload.directory:uploads}") String storageDirectory) {
        this.storageDirectory = Path.of(storageDirectory).toAbsolutePath().normalize();
    }

    public String store(MultipartFile image) throws IOException {
        if (image.isEmpty()) {
            throw new IllegalArgumentException("Välj en bild att ladda upp.");
        }
        String extension = validateImage(image);
        Files.createDirectories(storageDirectory);

        String filename = UUID.randomUUID() + "." + extension;
        Path destination = storageDirectory.resolve(filename).normalize();
        if (!destination.startsWith(storageDirectory)) {
            throw new IOException("Invalid upload destination");
        }

        Path temporaryFile = Files.createTempFile(storageDirectory, "upload-", ".tmp");
        try {
            try (InputStream input = image.getInputStream()) {
                Files.copy(input, temporaryFile, StandardCopyOption.REPLACE_EXISTING);
            }
            Files.move(temporaryFile, destination);
        } finally {
            Files.deleteIfExists(temporaryFile);
        }
        return filename;
    }

    private String validateImage(MultipartFile image) throws IOException {
        try (InputStream input = image.getInputStream();
             ImageInputStream imageInput = ImageIO.createImageInputStream(input)) {
            if (imageInput == null) {
                throw new IllegalArgumentException("Filen är inte en giltig bild.");
            }

            Iterator<ImageReader> readers = ImageIO.getImageReaders(imageInput);
            if (!readers.hasNext()) {
                throw new IllegalArgumentException("Filen är inte en giltig bild.");
            }

            ImageReader reader = readers.next();
            try {
                reader.setInput(imageInput, true, true);
                String extension = extensionFor(reader.getFormatName());
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > MAX_IMAGE_PIXELS) {
                    throw new IllegalArgumentException("Bildens upplösning är för stor.");
                }
                return extension;
            } finally {
                reader.dispose();
            }
        }
    }

    private String extensionFor(String formatName) {
        return switch (formatName.toLowerCase(Locale.ROOT)) {
            case "jpeg", "jpg" -> "jpg";
            case "png" -> "png";
            case "gif" -> "gif";
            case "bmp" -> "bmp";
            default -> throw new IllegalArgumentException("Bildformatet stöds inte. Använd JPEG, PNG, GIF eller BMP.");
        };
    }
}
