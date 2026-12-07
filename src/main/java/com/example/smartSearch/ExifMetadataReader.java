package com.example.smartSearch;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.drew.metadata.exif.ExifSubIFDDirectory;
import com.drew.metadata.exif.GpsDirectory;
import com.drew.lang.GeoLocation;
import org.springframework.stereotype.Component;

@Component
public class ExifMetadataReader {
    public Map<String, String> read(InputStream input) throws IOException {
        Metadata metadata;
        try {
            metadata = ImageMetadataReader.readMetadata(input);
        } catch (ImageProcessingException exception) {
            return Map.of();
        }

        Map<String, String> result = new LinkedHashMap<>();
        ExifIFD0Directory ifd0 = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
        addDescription(result, "Kamera", ifd0, ExifIFD0Directory.TAG_MAKE);
        addDescription(result, "Kameramodell", ifd0, ExifIFD0Directory.TAG_MODEL);
        addDescription(result, "Programvara", ifd0, ExifIFD0Directory.TAG_SOFTWARE);
        addDescription(result, "Datum", ifd0, ExifIFD0Directory.TAG_DATETIME);
        addDescription(result, "Orientering", ifd0, ExifIFD0Directory.TAG_ORIENTATION);

        ExifSubIFDDirectory subIfd = metadata.getFirstDirectoryOfType(ExifSubIFDDirectory.class);
        addDescription(result, "Datum då bilden togs", subIfd, ExifSubIFDDirectory.TAG_DATETIME_ORIGINAL);
        addDescription(result, "ISO", subIfd, ExifSubIFDDirectory.TAG_ISO_EQUIVALENT);

        GpsDirectory gps = metadata.getFirstDirectoryOfType(GpsDirectory.class);
        if (gps != null) {
            GeoLocation location = gps.getGeoLocation();
            if (location != null && (location.getLatitude() != 0 || location.getLongitude() != 0)) {
                result.put("GPS-koordinater", location.getLatitude() + ", " + location.getLongitude());
            }
        }
        return Map.copyOf(result);
    }

    private void addDescription(Map<String, String> result, String label,
                                com.drew.metadata.Directory directory, int tagType) {
        if (directory != null && directory.containsTag(tagType)) {
            String description = directory.getDescription(tagType);
            if (description != null && !description.isBlank()) {
                result.put(label, description);
            }
        }
    }
}
