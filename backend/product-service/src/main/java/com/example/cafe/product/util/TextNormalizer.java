package com.example.cafe.product.util;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class TextNormalizer {
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");

    private TextNormalizer() {}

    /** Chuẩn hoá chuỗi tiếng Việt không dấu, chữ thường, gọn khoảng trắng. */
    public static String normalize(String input) {
        if (input == null) return "";
        String replaced = input.replace('đ', 'd').replace('Đ', 'D');
        String decomposed = Normalizer.normalize(replaced, Normalizer.Form.NFD);
        String stripped = COMBINING_MARKS.matcher(decomposed).replaceAll("");
        return stripped.toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", " ");
    }

    /** Sinh slug URL thân thiện từ tên tiếng Việt. */
    public static String slugify(String input) {
        String norm = normalize(input);
        String slug = NON_ALNUM.matcher(norm).replaceAll("-");
        return slug.replaceAll("^-+|-+$", "");
    }

    public static List<String> parseCsv(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
    }

    public static String toCsv(List<String> values) {
        if (values == null || values.isEmpty()) return "";
        return values.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .distinct()
                .reduce((a, b) -> a + "," + b)
                .orElse("");
    }
}
