package com.example.cafe.recommendation.controller;

import com.cafe.common.error.ApiException;
import com.cafe.common.web.AuthContextHolder;
import com.example.cafe.recommendation.dto.QuizDtos.QuizResult;
import com.example.cafe.recommendation.service.QuizService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/quiz")
public class QuizController {

    private final int appTier;
    private final QuizService quizService;

    public QuizController(@Value("${app.tier:1}") int appTier,
                          QuizService quizService) {
        this.appTier = appTier;
        this.quizService = quizService;
    }

    @GetMapping
    public Map<String, Object> getQuiz() {
        requireTier3();
        return Map.of("questions", quizService.getQuestions());
    }

    @PostMapping("/answers")
    public QuizResult submitAnswers(@RequestBody(required = false) Map<String, Object> body) {
        requireTier3();
        Map<String, String> answers = extractAnswers(body);
        return quizService.evaluateAndRecommend(answers, AuthContextHolder.get());
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> extractAnswers(Map<String, Object> body) {
        if (body == null || body.isEmpty()) {
            return Map.of();
        }
        Object nested = body.get("answers");
        Map<?, ?> source = (nested instanceof Map<?, ?> m) ? m : body;
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : source.entrySet()) {
            if (e.getKey() != null && e.getValue() != null) {
                result.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
            }
        }
        return result;
    }

    private void requireTier3() {
        if (appTier < 3) {
            throw ApiException.featureUnavailable("Tính năng quiz khẩu vị chưa được kích hoạt ở tầng hiện tại");
        }
    }
}
