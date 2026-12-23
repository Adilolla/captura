package com.captura;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import static com.captura.Models.Asset;

@Service
class AssetStorage {
    private final Path root;
    private final Store store;
    AssetStorage(@Value("${captura.storage-path}") String path, Store store) { this.root = Path.of(path).toAbsolutePath().normalize(); this.store = store; }
    Asset upload(String project, MultipartFile file, String classification) {
        if (file.isEmpty() || file.getSize() > 8L * 1024 * 1024) throw ApiException.bad("Each image must be under 8 MB.");
        String role = classification == null ? "UNKNOWN" : classification.toUpperCase(Locale.ROOT);
        if (!Set.of("UNKNOWN", "DOCUMENT", "PHOTO", "LOGO").contains(role)) throw ApiException.bad("Choose a valid image type.");
        try {
            byte[] original = file.getBytes();
            String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original));
            Asset duplicate=store.assets(project).stream().filter(a -> a.sha256().equals(sha) && a.classification().equals(role)).findFirst().orElse(null);
            if(duplicate!=null) return duplicate;
            if (store.assets(project).size() >= 10) throw ApiException.bad("A project can have up to 10 images.");
            BufferedImage image;
            String format;
            try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(original))) {
                Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) throw ApiException.bad("Upload a valid JPG, PNG, or WebP image.");
                ImageReader reader = readers.next();
                try {
                    reader.setInput(input, true, true);
                    format = reader.getFormatName().toLowerCase(Locale.ROOT);
                    if (!Set.of("jpeg", "jpg", "png", "webp").contains(format)) throw ApiException.bad("Upload a JPG, PNG, or WebP image.");
                    int width = reader.getWidth(0), height = reader.getHeight(0);
                    if (width < 1 || height < 1 || width > 8000 || height > 8000 || (long) width * height > 24_000_000) throw ApiException.bad("Image dimensions are too large.");
                    image = reader.read(0);
                    if (image == null) throw ApiException.bad("This image could not be read.");
                } finally { reader.dispose(); }
            }
            String key = UUID.randomUUID().toString();
            Files.createDirectories(root);
            // Keep original private; display/OCR uses a metadata-free re-encoding.
            Files.write(root.resolve(key + ".original"), original);
            try (ByteArrayOutputStream clean = new ByteArrayOutputStream()) {
                if (!ImageIO.write(image, "png", clean)) throw new IllegalStateException("PNG encoder unavailable");
                Files.write(root.resolve(key + ".png"), clean.toByteArray());
            }
            String filename = file.getOriginalFilename() == null ? "Image" : Path.of(file.getOriginalFilename()).getFileName().toString();
            filename = filename.replaceAll("[\\p{Cntrl}]", "");
            if (filename.length() > 200) filename = filename.substring(0, 200);
            Asset asset = new Asset(store.id(), project, key, filename, "image/png", original.length, sha, role, "");
            store.saveAsset(asset);
            return asset;
        } catch (ApiException e) { throw e; } catch (Exception e) { throw ApiException.bad("This image could not be processed. Try another image."); }
    }
    byte[] clean(Asset asset) { try { return Files.readAllBytes(root.resolve(asset.storageKey() + ".png")); } catch (Exception e) { throw ApiException.notFound(); } }
    void delete(Asset asset) { try { Files.deleteIfExists(root.resolve(asset.storageKey()+".png")); Files.deleteIfExists(root.resolve(asset.storageKey()+".original")); } catch(Exception e) { throw new IllegalStateException("Could not remove private asset",e); } }
}
