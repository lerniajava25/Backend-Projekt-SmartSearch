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

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Service
public class ImageStorageService {
    private static final long MAX_IMAGE_PIXELS = 40_000_000L;

    private final Path storageDirectory;
    private final S3Client s3Client;
    private final String bucketName;
    private final boolean useS3;

    @Autowired
    public ImageStorageService(
            @Value("${smartsearch.upload.directory:uploads}") String storageDirectory,
            ObjectProvider<S3Client> s3ClientProvider,
            @Value("${smartsearch.upload.storage:s3}") String storageMode,
            @Value("${s3.bucket-name:a045f2}") String bucketName) {
        this(storageDirectory, s3ClientProvider.getIfAvailable(), storageMode, bucketName);
    }

    ImageStorageService(String storageDirectory) {
        this(storageDirectory, (S3Client) null, "local", "a045f2");
    }

    ImageStorageService(String storageDirectory, S3Client s3Client, String bucketName) {
        this(storageDirectory, s3Client, "s3", bucketName);
    }

    private ImageStorageService(String storageDirectory, S3Client s3Client, String storageMode, String bucketName) {
        this.storageDirectory = Path.of(storageDirectory).toAbsolutePath().normalize();
        if (!storageMode.equals("local") && !storageMode.equals("s3")) {
            throw new IllegalArgumentException("Unsupported image storage mode: " + storageMode);
        }
        if (storageMode.equals("s3") && s3Client == null) {
            throw new IllegalStateException("S3 storage is enabled but no S3 client is configured.");
        }
        this.s3Client = s3Client;
        this.bucketName = bucketName;
        this.useS3 = storageMode.equals("s3");
    }

    public String store(MultipartFile image) throws IOException {
        if (image.isEmpty()) {
            throw new IllegalArgumentException("Välj en bild att ladda upp.");
        }
        String extension = validateImage(image);
        String filename = UUID.randomUUID() + "." + extension;
        if (useS3) {
            storeInS3(image, filename, extension);
            return filename;
        }

        Files.createDirectories(storageDirectory);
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

    public byte[] loadImageBytes(String filename) throws IOException {
        if (useS3) {
            GetObjectRequest request = GetObjectRequest.builder()
                    .bucket(bucketName)
                    .key(filename)
                    .build();
            try (InputStream input = s3Client.getObject(request)) {
                return input.readAllBytes();
            } catch (SdkException exception) {
                throw new IOException("Could not load image from S3", exception);
            }
        }

        Path file = storageDirectory.resolve(filename).normalize();
        if (!file.startsWith(storageDirectory) || !Files.exists(file)) {
            throw new IOException("Image not found locally");
        }
        return Files.readAllBytes(file);
    }

    /**
     * Sparar bildens information (EXIF-metadata och plats) som JSON i samma lagring som bilden
     * (S3 Garage, eller lokalt vid utvecklingstester), under nyckeln metadata/{filnamn}.json.
     */
    public String storeMetadataJson(String filename, byte[] json) throws IOException {
        String key = "metadata/" + filename + ".json";
        if (useS3) {
            PutObjectRequest request = PutObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .contentType("application/json")
                    .build();
            try {
                s3Client.putObject(request, RequestBody.fromBytes(json));
            } catch (SdkException exception) {
                throw new IOException("Could not store image metadata in S3", exception);
            }
            return key;
        }

        Path destination = storageDirectory.resolve(key).normalize();
        if (!destination.startsWith(storageDirectory)) {
            throw new IOException("Invalid metadata destination");
        }
        Files.createDirectories(destination.getParent());
        Files.write(destination, json);
        return key;
    }

    private void storeInS3(MultipartFile image, String key, String extension) throws IOException {
        String contentType = switch (extension) {
            case "jpg" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "bmp" -> "image/bmp";
            default -> throw new IllegalStateException("Unexpected validated image extension");
        };
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .contentType(contentType)
                .build();
        try (InputStream input = image.getInputStream()) {
            s3Client.putObject(request, RequestBody.fromInputStream(input, image.getSize()));
        } catch (SdkException exception) {
            throw new IOException("Could not store uploaded image in S3", exception);
        }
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

