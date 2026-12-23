package com.example.cafe.marketing;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.example.cafe.marketing.service.ReviewPhotoValidator;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReviewPhotoValidatorTest {

    private final ReviewPhotoValidator validator = new ReviewPhotoValidator();

    @Test
    void acceptsValidJpegPngAndWebpMagicBytes() {
        byte[] jpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10};
        ReviewPhotoValidator.ValidatedImage jpegRes = validator.validateBytes(jpeg);
        assertThat(jpegRes.extension()).isEqualTo("jpg");
        assertThat(jpegRes.contentType()).isEqualTo("image/jpeg");

        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        ReviewPhotoValidator.ValidatedImage pngRes = validator.validateBytes(png);
        assertThat(pngRes.extension()).isEqualTo("png");
        assertThat(pngRes.contentType()).isEqualTo("image/png");

        byte[] webp = new byte[]{'R', 'I', 'F', 'F', 0x24, 0x00, 0x00, 0x00, 'W', 'E', 'B', 'P', 'V', 'P', '8'};
        ReviewPhotoValidator.ValidatedImage webpRes = validator.validateBytes(webp);
        assertThat(webpRes.extension()).isEqualTo("webp");
        assertThat(webpRes.contentType()).isEqualTo("image/webp");
    }

    @Test
    void rejectsSpoofedExtensionWithInvalidMagicBytesAs415() {
        byte[] fakeJpg = "<html>not a real jpeg</html>".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> validator.validateBytes(fakeJpg))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getCode()).isEqualTo(ErrorCode.UNSUPPORTED_MEDIA_TYPE);
                    assertThat(api.getStatus()).isEqualTo(415);
                });
    }

    @Test
    void rejectsFileLargerThanTwoMegabytesAs413() {
        byte[] oversized = new byte[(int) ReviewPhotoValidator.MAX_FILE_SIZE_BYTES + 1];
        oversized[0] = (byte) 0xFF;
        oversized[1] = (byte) 0xD8;
        oversized[2] = (byte) 0xFF;

        assertThatThrownBy(() -> validator.validateBytes(oversized))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getCode()).isEqualTo(ErrorCode.FILE_TOO_LARGE);
                    assertThat(api.getStatus()).isEqualTo(413);
                });
    }

    @Test
    void rejectsMoreThanThreePhotos() {
        validator.validateCount(3);
        assertThatThrownBy(() -> validator.validateCount(4))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test
    void blocksPathTraversalInPhotoFilenames() {
        Path base = Path.of("/data/review-photos");
        assertThat(validator.resolveSafePath(base, "abc-123.jpg"))
                .isEqualTo(base.toAbsolutePath().normalize().resolve("abc-123.jpg"));

        for (String bad : new String[]{"../etc/passwd", "..", "a/b.jpg", "a\\b.jpg", "foo..bar.jpg", ""}) {
            assertThatThrownBy(() -> validator.resolveSafePath(base, bad))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        }
    }
}
