package com.example.smartSearch.service;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.zip.CRC32;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

import org.springframework.stereotype.Component;

/**
 * Skriver in latitud/longitud som GPS-EXIF i en bild så att användaren kan ladda ner bilden med platsen.
 * <ul>
 *     <li>JPEG: GPS läggs i EXIF-segmentet (APP1). Befintlig EXIF-metadata behålls.</li>
 *     <li>PNG: GPS läggs i ett eXIf-chunk. Befintlig EXIF-metadata behålls.</li>
 *     <li>GIF/BMP: formaten saknar stöd för EXIF, så bilden konverteras till JPEG med GPS.</li>
 * </ul>
 */
@Component
public class ExifGpsWriter {

    public record GeotaggedImage(byte[] bytes, String extension, String contentType) {
    }

    private static final byte[] EXIF_HEADER = {'E', 'x', 'i', 'f', 0, 0};
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final int TAG_GPS_IFD = 0x8825;
    private static final int TYPE_BYTE = 1;
    private static final int TYPE_ASCII = 2;
    private static final int TYPE_LONG = 4;
    private static final int TYPE_RATIONAL = 5;
    private static final int MAX_APP1_PAYLOAD = 65533;

    public GeotaggedImage write(byte[] image, String extension, double latitude, double longitude)
            throws IOException {
        if (latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("Ogiltiga koordinater");
        }
        return switch (extension.toLowerCase()) {
            case "jpg", "jpeg" -> new GeotaggedImage(writeJpeg(image, latitude, longitude), "jpg", "image/jpeg");
            case "png" -> new GeotaggedImage(writePng(image, latitude, longitude), "png", "image/png");
            default -> new GeotaggedImage(
                    writeJpeg(convertToJpeg(image), latitude, longitude), "jpg", "image/jpeg");
        };
    }

    // ---------------------------------------------------------------- JPEG

    private byte[] writeJpeg(byte[] jpeg, double latitude, double longitude) throws IOException {
        if (jpeg.length < 4 || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8) {
            throw new IOException("Bilden är inte en giltig JPEG");
        }
        List<byte[]> segments = new ArrayList<>();
        byte[] existingTiff = null;
        int pos = 2;
        while (pos + 4 <= jpeg.length) {
            if ((jpeg[pos] & 0xFF) != 0xFF) {
                throw new IOException("Ogiltig JPEG-struktur");
            }
            int marker = jpeg[pos + 1] & 0xFF;
            if (marker == 0xDA || marker == 0xD9) {
                break; // Start of scan – resten är bilddata
            }
            int length = ((jpeg[pos + 2] & 0xFF) << 8) | (jpeg[pos + 3] & 0xFF);
            int end = pos + 2 + length;
            if (length < 2 || end > jpeg.length) {
                throw new IOException("Ogiltig JPEG-struktur");
            }
            byte[] segment = Arrays.copyOfRange(jpeg, pos, end);
            boolean isExif = marker == 0xE1 && length >= 8
                    && Arrays.equals(Arrays.copyOfRange(jpeg, pos + 4, pos + 10), EXIF_HEADER);
            if (isExif && existingTiff == null) {
                existingTiff = Arrays.copyOfRange(jpeg, pos + 10, end);
            } else {
                segments.add(segment);
            }
            pos = end;
        }

        byte[] tiff = addGps(existingTiff, latitude, longitude);
        if (tiff.length + EXIF_HEADER.length > MAX_APP1_PAYLOAD) {
            // Befintlig EXIF är för stor för att få plats tillsammans med GPS – skriv bara GPS
            tiff = addGps(null, latitude, longitude);
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream(jpeg.length + 512);
        out.write(0xFF);
        out.write(0xD8);
        int insertAt = (!segments.isEmpty() && (segments.get(0)[1] & 0xFF) == 0xE0) ? 1 : 0; // efter JFIF (APP0)
        for (int i = 0; i < insertAt; i++) {
            out.write(segments.get(i));
        }
        int app1Length = 2 + EXIF_HEADER.length + tiff.length;
        out.write(0xFF);
        out.write(0xE1);
        out.write(app1Length >> 8);
        out.write(app1Length & 0xFF);
        out.write(EXIF_HEADER);
        out.write(tiff);
        for (int i = insertAt; i < segments.size(); i++) {
            out.write(segments.get(i));
        }
        out.write(jpeg, pos, jpeg.length - pos);
        return out.toByteArray();
    }

    private byte[] convertToJpeg(byte[] image) throws IOException {
        BufferedImage source = ImageIO.read(new ByteArrayInputStream(image));
        if (source == null) {
            throw new IOException("Bilden kunde inte läsas");
        }
        BufferedImage rgb = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = rgb.createGraphics();
        graphics.setColor(java.awt.Color.WHITE);
        graphics.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
        graphics.drawImage(source, 0, 0, null);
        graphics.dispose();

        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(output);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.95f);
            writer.write(null, new IIOImage(rgb, null, null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    // ---------------------------------------------------------------- PNG

    private record PngChunk(String type, int start, int end) {
    }

    private byte[] writePng(byte[] png, double latitude, double longitude) throws IOException {
        if (png.length < 8 || !Arrays.equals(Arrays.copyOfRange(png, 0, 8), PNG_SIGNATURE)) {
            throw new IOException("Bilden är inte en giltig PNG");
        }

        // Läs och validera alla chunks först, så att en trasig fil avvisas innan något skrivs
        List<PngChunk> chunks = new ArrayList<>();
        byte[] existingTiff = null;
        int firstDataIndex = -1;
        int pos = 8;
        while (pos < png.length) {
            if (pos + 12 > png.length) {
                throw new IOException("Ogiltig PNG-struktur");
            }
            long length = ByteBuffer.wrap(png, pos, 4).getInt() & 0xFFFFFFFFL;
            long end = pos + 12L + length;
            if (length > Integer.MAX_VALUE || end > png.length) {
                throw new IOException("Ogiltig PNG-struktur");
            }
            String type = new String(png, pos + 4, 4, StandardCharsets.ISO_8859_1);
            if (type.equals("eXIf") && existingTiff == null) {
                // Behåll befintlig EXIF även om chunket ligger efter bilddatan
                existingTiff = Arrays.copyOfRange(png, pos + 8, pos + 8 + (int) length);
            }
            if (type.equals("IDAT") && firstDataIndex < 0) {
                firstDataIndex = chunks.size();
            }
            chunks.add(new PngChunk(type, pos, (int) end));
            pos = (int) end;
            if (type.equals("IEND")) {
                break;
            }
        }
        if (firstDataIndex < 0) {
            throw new IOException("PNG saknar bilddata");
        }

        byte[] tiff = addGps(existingTiff, latitude, longitude);
        ByteArrayOutputStream out = new ByteArrayOutputStream(png.length + 512);
        out.write(PNG_SIGNATURE);
        for (int i = 0; i < chunks.size(); i++) {
            PngChunk chunk = chunks.get(i);
            if (i == firstDataIndex) {
                writePngChunk(out, "eXIf", tiff); // eXIf måste ligga före bilddatan
            }
            if (!chunk.type().equals("eXIf")) {
                out.write(png, chunk.start(), chunk.end() - chunk.start());
            }
        }
        return out.toByteArray();
    }

    private void writePngChunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
        byte[] typeBytes = type.getBytes(StandardCharsets.ISO_8859_1);
        out.write(ByteBuffer.allocate(4).putInt(data.length).array());
        out.write(typeBytes);
        out.write(data);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        out.write(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }

    // ---------------------------------------------------------------- TIFF/EXIF

    private record Entry(int tag, int type, int count, byte[] valueOrOffset) {
    }

    /**
     * Lägger till ett GPS-IFD i TIFF-strukturen. Den befintliga datan lämnas orörd (alla offsets gäller fortfarande);
     * en ny kopia av IFD0 med GPS-pekare och själva GPS-IFD:t läggs sist, och headern pekas om till den nya IFD0.
     */
    private byte[] addGps(byte[] existingTiff, double latitude, double longitude) {
        ByteOrder order = ByteOrder.BIG_ENDIAN;
        List<Entry> ifd0 = new ArrayList<>();
        long nextIfd = 0;
        byte[] base;

        if (existingTiff != null && existingTiff.length >= 8 && isValidTiffHeader(existingTiff)) {
            order = existingTiff[0] == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN;
            ByteBuffer in = ByteBuffer.wrap(existingTiff).order(order);
            long ifd0Offset = in.getInt(4) & 0xFFFFFFFFL;
            if (ifd0Offset + 2 <= existingTiff.length) {
                int count = in.getShort((int) ifd0Offset) & 0xFFFF;
                int entriesEnd = (int) ifd0Offset + 2 + count * 12;
                if (entriesEnd + 4 <= existingTiff.length) {
                    for (int i = 0; i < count; i++) {
                        int at = (int) ifd0Offset + 2 + i * 12;
                        int tag = in.getShort(at) & 0xFFFF;
                        if (tag == TAG_GPS_IFD) {
                            continue; // ersätts av den nya platsen
                        }
                        ifd0.add(new Entry(tag, in.getShort(at + 2) & 0xFFFF, in.getInt(at + 4),
                                Arrays.copyOfRange(existingTiff, at + 8, at + 12)));
                    }
                    nextIfd = in.getInt(entriesEnd) & 0xFFFFFFFFL;
                    base = existingTiff;
                } else {
                    base = emptyTiffHeader(order);
                    ifd0.clear();
                }
            } else {
                base = emptyTiffHeader(order);
            }
        } else {
            base = emptyTiffHeader(order);
        }

        int newIfd0Offset = base.length + (base.length % 2);
        int ifd0Size = 2 + (ifd0.size() + 1) * 12 + 4;
        int gpsIfdOffset = newIfd0Offset + ifd0Size;
        int gpsEntryCount = 5;
        int gpsDataOffset = gpsIfdOffset + 2 + gpsEntryCount * 12 + 4;

        ifd0.add(new Entry(TAG_GPS_IFD, TYPE_LONG, 1, intBytes(gpsIfdOffset, order)));
        ifd0.sort(Comparator.comparingInt(Entry::tag));

        int total = gpsDataOffset + 2 * 24;
        ByteBuffer out = ByteBuffer.allocate(total).order(order);
        out.put(base);
        out.position(newIfd0Offset);
        out.putShort((short) ifd0.size());
        for (Entry entry : ifd0) {
            out.putShort((short) entry.tag());
            out.putShort((short) entry.type());
            out.putInt(entry.count());
            out.put(entry.valueOrOffset());
        }
        out.putInt((int) nextIfd);

        // GPS-IFD
        out.putShort((short) gpsEntryCount);
        putEntry(out, 0x0000, TYPE_BYTE, 4, new byte[]{2, 3, 0, 0});                            // GPSVersionID
        putEntry(out, 0x0001, TYPE_ASCII, 2, new byte[]{(byte) (latitude >= 0 ? 'N' : 'S'), 0, 0, 0});
        putEntry(out, 0x0002, TYPE_RATIONAL, 3, intBytes(gpsDataOffset, order));               // GPSLatitude
        putEntry(out, 0x0003, TYPE_ASCII, 2, new byte[]{(byte) (longitude >= 0 ? 'E' : 'W'), 0, 0, 0});
        putEntry(out, 0x0004, TYPE_RATIONAL, 3, intBytes(gpsDataOffset + 24, order));          // GPSLongitude
        out.putInt(0);
        putDegrees(out, Math.abs(latitude));
        putDegrees(out, Math.abs(longitude));

        // Peka om headern till den nya IFD0
        out.putInt(4, newIfd0Offset);
        return out.array();
    }

    private boolean isValidTiffHeader(byte[] tiff) {
        boolean intel = tiff[0] == 'I' && tiff[1] == 'I';
        boolean motorola = tiff[0] == 'M' && tiff[1] == 'M';
        if (!intel && !motorola) {
            return false;
        }
        ByteBuffer in = ByteBuffer.wrap(tiff).order(intel ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        return in.getShort(2) == 42;
    }

    private byte[] emptyTiffHeader(ByteOrder order) {
        ByteBuffer header = ByteBuffer.allocate(8).order(order);
        header.put(order == ByteOrder.LITTLE_ENDIAN ? (byte) 'I' : (byte) 'M');
        header.put(order == ByteOrder.LITTLE_ENDIAN ? (byte) 'I' : (byte) 'M');
        header.putShort((short) 42);
        header.putInt(0);
        return header.array();
    }

    private void putEntry(ByteBuffer out, int tag, int type, int count, byte[] value) {
        out.putShort((short) tag);
        out.putShort((short) type);
        out.putInt(count);
        out.put(value);
    }

    private void putDegrees(ByteBuffer out, double value) {
        int degrees = (int) value;
        double minutesFull = (value - degrees) * 60;
        int minutes = (int) minutesFull;
        long seconds = Math.round((minutesFull - minutes) * 60 * 10000);
        out.putInt(degrees).putInt(1);
        out.putInt(minutes).putInt(1);
        out.putInt((int) seconds).putInt(10000);
    }

    private byte[] intBytes(int value, ByteOrder order) {
        return ByteBuffer.allocate(4).order(order).putInt(value).array();
    }
}
