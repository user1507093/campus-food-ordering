package com.campus.order.web;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.campus.order.service.AiService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import tools.jackson.databind.json.JsonMapper;

/**
 * AI 对话接口（密钥只在后端，前端不接触）
 */
@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final AiService aiService;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public AiController(AiService aiService) {
        this.aiService = aiService;
    }

    @PostMapping("/chat")
    public Map<String, Object> chat(@Valid @RequestBody ChatRequest request) {
        return aiService.chat(request.getMessage(), toHistory(request.getHistory()));
    }

    /**
     * 流式回复（NDJSON）：逐行返回 {type:"delta",text}，最后一行 {type:"done",dish,order}
     */
    @PostMapping(value = "/chat/stream", produces = "application/x-ndjson;charset=UTF-8")
    public void stream(@Valid @RequestBody ChatRequest request, HttpServletResponse response) throws IOException {
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/x-ndjson;charset=UTF-8");
        PrintWriter writer = response.getWriter();

        Map<String, Object> result = aiService.chat(request.getMessage(), toHistory(request.getHistory()));
        String text = String.valueOf(result.getOrDefault("text", ""));
        for (int i = 0; i < text.length(); i += 2) {
            String chunk = text.substring(i, Math.min(i + 2, text.length()));
            Map<String, Object> delta = new LinkedHashMap<>();
            delta.put("type", "delta");
            delta.put("text", chunk);
            writer.println(jsonMapper.writeValueAsString(delta));
            writer.flush();
            try {
                Thread.sleep(25);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        Map<String, Object> done = new LinkedHashMap<>();
        done.put("type", "done");
        done.put("dishes", result.get("dishes"));
        done.put("dish", result.get("dish"));
        done.put("order", result.get("order"));
        writer.println(jsonMapper.writeValueAsString(done));
        writer.flush();
    }

    private List<Map<String, String>> toHistory(List<HistoryMessage> history) {
        if (history == null || history.isEmpty()) {
            return List.of();
        }
        List<Map<String, String>> result = new ArrayList<>();
        int start = Math.max(0, history.size() - 10);
        for (int i = start; i < history.size(); i++) {
            HistoryMessage item = history.get(i);
            if (item == null || item.getRole() == null || item.getContent() == null) {
                continue;
            }
            if (!"user".equals(item.getRole()) && !"assistant".equals(item.getRole())) {
                continue;
            }
            result.add(Map.of("role", item.getRole(), "content", item.getContent()));
        }
        return result;
    }

    public static class ChatRequest {

        @NotBlank(message = "消息不能为空")
        private String message;

        private List<HistoryMessage> history;

        public String getMessage() {
            return message;
        }

        public void setMessage(String message) {
            this.message = message;
        }

        public List<HistoryMessage> getHistory() {
            return history;
        }

        public void setHistory(List<HistoryMessage> history) {
            this.history = history;
        }
    }

    public static class HistoryMessage {

        private String role;
        private String content;

        public String getRole() {
            return role;
        }

        public void setRole(String role) {
            this.role = role;
        }

        public String getContent() {
            return content;
        }

        public void setContent(String content) {
            this.content = content;
        }
    }
}
