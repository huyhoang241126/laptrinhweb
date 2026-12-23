package com.example.cafe.recommendation.dto;

import com.example.cafe.recommendation.client.ProductClient.ProductSummaryDto;

import java.util.List;
import java.util.Map;

public final class QuizDtos {
    private QuizDtos() {}

    public record QuizOption(String id, String label) {}

    public record QuizQuestion(String id, String text, List<QuizOption> options) {}

    public record TasteProfile(
            List<String> flavors,
            String caffeine,
            String sweetness,
            boolean milk
    ) {}

    public record QuizResult(
            TasteProfile profile,
            List<ProductSummaryDto> products
    ) {}

    public record QuizAnswersRequest(Map<String, String> answers) {}
}
