package com.example.cafe.marketing.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * Kiểm tra ảnh đánh giá theo H8.4:
 * - Tối đa 3 ảnh, mỗi ảnh <= 2 MB (413 FILE_TOO_LARGE)
 * - Magic bytes: JPEG (FF D8 FF), PNG (89 50 4E 47), WebP (RIFF....WEBP) (415 UNSUPPORTED_MEDIA_TYPE)
 * - Chặn path traversal (..) khi phục vụ ảnh
 */
@Component
public class ReviewPhotoValidator {

    public static final int MAX_PHOTOS = 3;
    public static final long MAX_FILE_SIZE_BYTES = 2L * 1024L * 1024L;
    private static final Pattern SAFE_FILENAME = Pattern.compile("^[a-zA-Z0-9._-]+$");

    public record ValidatedImage(String extension, String contentType) {}

    public void validateCount(int count) {
        if (count > MAX_PHOTOS) {
            throw ApiException.validation("Tối đa " + MAX_PHOTOS + " ảnh cho mỗi đánh giá");
        }
    }

    public ValidatedImage validateBytes(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new ApiException(ErrorCode.UNSUPPORTED_MEDIA_TYPE, "Tệp ảnh rỗng hoặc không hợp lệ");
        }
        if (bytes.length > MAX_FILE_SIZE_BYTES) {
            throw new ApiException(ErrorCode.FILE_TOO_LARGE, "Kích thước ảnh vượt quá 2 MB");
        }
        return detectMagicBytes(bytes);
    }

    public ValidatedImage detectMagicBytes(byte[] bytes) {
        if (bytes == null) {
            throw new ApiException(ErrorCode.UNSUPPORTED_MEDIA_TYPE, "Định dạng ảnh không được hỗ trợ");
        }
        // JPEG: FF D8 FF
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return new ValidatedImage("jpg", "image/jpeg");
        }
        // PNG: 89 50 4E 47
        if (bytes.length >= 4
                && (bytes[0] & 0xFF) == 0x89
                && (bytes[1] & 0xFF) == 0x50
                && (bytes[2] & 0xFF) == 0x4E
                && (bytes[3] & 0xFF) == 0x47) {
            return new ValidatedImage("png", "image/png");
        }
        // WebP: RIFF....WEBP
        if (bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return new ValidatedImage("webp", "image/webp");
        }
        throw new ApiException(ErrorCode.UNSUPPORTED_MEDIA_TYPE,
                "Chỉ chấp nhận ảnh JPEG, PNG hoặc WebP hợp lệ");
    }

    public Path resolveSafePath(Path baseDir, String filename) {
        if (filename == null || filename.isBlank()
                || filename.contains("..")
                || filename.contains("/")
                || filename.contains("\\")
                || !SAFE_FILENAME.matcher(filename).matches()) {
            throw ApiException.validation("Tên tệp ảnh không hợp lệ");
        }
        Path normalizedBase = baseDir.toAbsolutePath().normalize();
        Path resolved = normalizedBase.resolve(filename).normalize();
        if (!resolved.startsWith(normalizedBase) || resolved.equals(normalizedBase)) {
            throw ApiException.validation("Đường dẫn ảnh không hợp lệ");
        }
        return resolved;
    }

    public String contentTypeForFilename(String filename) {
        String lower = filename.toLowerCase();
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        return "application/octet-stream";
    }
}
