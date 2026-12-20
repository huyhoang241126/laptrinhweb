package com.example.cafe.product.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

@Service
public class ImageStorageService {
    public static final long MAX_BYTES = 2L * 1024 * 1024; // 2 MB

    private final Path uploadDir;

    public ImageStorageService(@Value("${app.upload-dir:/app/uploads/products}") String uploadDir) {
        this.uploadDir = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    public String storeProductImage(Long productId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.validation("Thiếu tệp ảnh");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new ApiException(ErrorCode.FILE_TOO_LARGE, "Tệp vượt quá 2 MB");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw ApiException.validation("Không đọc được tệp ảnh");
        }
        if (bytes.length > MAX_BYTES) {
            throw new ApiException(ErrorCode.FILE_TOO_LARGE, "Tệp vượt quá 2 MB");
        }
        String ext = detectImageExtension(bytes);
        if (ext == null) {
            throw new ApiException(ErrorCode.UNSUPPORTED_MEDIA_TYPE, "Chỉ hỗ trợ ảnh JPEG, PNG hoặc WebP");
        }

        String filename = "p" + productId + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12) + "." + ext;
        try {
            Files.createDirectories(uploadDir);
            Path target = uploadDir.resolve(filename).normalize();
            if (!target.startsWith(uploadDir)) {
                throw ApiException.validation("Tên tệp không hợp lệ");
            }
            Files.write(target, bytes);
        } catch (IOException e) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR, "Không lưu được tệp ảnh");
        }
        return "/api/products/images/" + filename;
    }

    public StoredImage loadImage(String filename) {
        if (filename == null || filename.isBlank() || filename.contains("..") || filename.contains("/") || filename.contains("\\")) {
            throw ApiException.notFound("Không tìm thấy ảnh");
        }
        Path target = uploadDir.resolve(filename).normalize();
        if (!target.startsWith(uploadDir) || !Files.exists(target)) {
            throw ApiException.notFound("Không tìm thấy ảnh");
        }
        try {
            Resource resource = new UrlResource(target.toUri());
            MediaType mediaType = mediaTypeForFilename(filename);
            return new StoredImage(resource, mediaType);
        } catch (Exception e) {
            throw ApiException.notFound("Không tìm thấy ảnh");
        }
    }

    public static String detectImageExtension(byte[] b) {
        if (b == null || b.length < 12) return null;
        // JPEG: FF D8 FF
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return "png";
        }
        // WebP: RIFF....WEBP
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "webp";
        }
        return null;
    }

    private MediaType mediaTypeForFilename(String filename) {
        String lower = filename.toLowerCase();
        if (lower.endsWith(".png")) return MediaType.IMAGE_PNG;
        if (lower.endsWith(".webp")) return MediaType.parseMediaType("image/webp");
        return MediaType.IMAGE_JPEG;
    }

    public record StoredImage(Resource resource, MediaType mediaType) {}
}
