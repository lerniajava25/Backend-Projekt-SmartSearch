package com.example.smartSearch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;

import org.junit.jupiter.api.Test;

class ExifMetadataReaderTests {
    private final ExifMetadataReader reader = new ExifMetadataReader();

    @Test
    void readsCameraMakeFromJpegExif() throws IOException {
        Map<String, String> metadata = reader.read(new ByteArrayInputStream(jpegWithMake("Canon")));

        assertEquals("Canon", metadata.get("Kamera"));
    }

    @Test
    void returnsEmptyMetadataWhenImageHasNoExif() throws IOException {
        assertTrue(reader.read(new ByteArrayInputStream(
                new byte[] { (byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xd9 })).isEmpty());
        assertTrue(reader.read(new ByteArrayInputStream(new byte[] { 1, 2, 3 })).isEmpty());
    }

    private byte[] jpegWithMake(String make) throws IOException {
        byte[] makeBytes = (make + "\0").getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        ByteArrayOutputStream tiff = new ByteArrayOutputStream();
        tiff.write(new byte[] {
                'I', 'I', 42, 0,
                8, 0, 0, 0,
                1, 0,
                0x0f, 0x01, 2, 0,
                (byte) makeBytes.length, 0, 0, 0,
                26, 0, 0, 0,
                0, 0, 0, 0
        });
        tiff.write(makeBytes);

        byte[] tiffBytes = tiff.toByteArray();
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        jpeg.write(new byte[] {
                (byte) 0xff, (byte) 0xd8,
                (byte) 0xff, (byte) 0xe1,
                (byte) ((tiffBytes.length + 8) >> 8), (byte) (tiffBytes.length + 8),
                'E', 'x', 'i', 'f', 0, 0
        });
        jpeg.write(tiffBytes);
        jpeg.write(new byte[] { (byte) 0xff, (byte) 0xd9 });
        return jpeg.toByteArray();
    }
}
