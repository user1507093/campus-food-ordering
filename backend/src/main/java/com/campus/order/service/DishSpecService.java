package com.campus.order.service;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import com.campus.order.entity.Dish;
import com.campus.order.web.ApiException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 菜品规格解析与供应时段判断
 */
@Service
public class DishSpecService {

    private static final String DEFAULT_SPECS = """
            {"sizes":[{"name":"标准份","delta":0}],
             "spices":[{"name":"不辣","delta":0}],
             "extras":[{"name":"不加料","delta":0}]}
            """;

    private final JsonMapper objectMapper = JsonMapper.builder().build();

    public record Spec(String key, String text, int price) {
    }

    public String defaultSpecs() {
        return DEFAULT_SPECS;
    }

    /** 校验商家提交的规格 JSON，返回可保存的文本 */
    public String validateSpecs(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            return DEFAULT_SPECS;
        }
        if (text.length() > 4000) {
            throw new ApiException(400, "规格配置过长");
        }
        try {
            JsonNode root = objectMapper.readTree(text);
            if (root == null || !root.isObject()) {
                throw new ApiException(400, "规格配置必须是 JSON 对象");
            }
            boolean any = false;
            for (String field : List.of("sizes", "spices", "extras")) {
                JsonNode options = root.get(field);
                if (options == null) {
                    continue;
                }
                if (!options.isArray() || options.size() == 0) {
                    throw new ApiException(400, field + " 必须是非空数组");
                }
                List<String> names = new ArrayList<>();
                for (JsonNode option : options) {
                    String name = option.path("name").asText("").trim();
                    if (name.isEmpty()) {
                        throw new ApiException(400, field + " 中存在空名称");
                    }
                    if (names.contains(name)) {
                        throw new ApiException(400, field + " 中存在重复名称：" + name);
                    }
                    names.add(name);
                    if (option.path("delta").asInt(0) < 0) {
                        throw new ApiException(400, field + " 的加价不能为负数");
                    }
                }
                any = true;
            }
            if (!any) {
                throw new ApiException(400, "规格配置至少包含 sizes/spices/extras 之一");
            }
            return text;
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(400, "规格配置格式不正确，请检查后重试");
        }
    }

    /**
     * 解析规格键：份量|辣度|加料，并计算成交单价。
     * 未传或 default 视为默认规格，价格为基础价。
     */
    public Spec resolve(Dish dish, String specKey) {
        if (specKey == null || specKey.isBlank() || "default".equals(specKey)) {
            return new Spec("default", "", dish.getPrice());
        }
        JsonNode root = readSpecs(dish);
        String[] parts = specKey.split("\\|", -1);
        List<String> textParts = new ArrayList<>();
        int delta = 0;
        delta += resolveOption(root, "sizes", parts.length > 0 ? parts[0] : "", textParts);
        delta += resolveOption(root, "spices", parts.length > 1 ? parts[1] : "", textParts);
        delta += resolveOption(root, "extras", parts.length > 2 ? parts[2] : "", textParts);
        return new Spec(specKey, String.join(" · ", textParts), dish.getPrice() + delta);
    }

    /** 当前时间是否在供应时段内（未配置视为全天） */
    public boolean isSupplyAvailable(Dish dish) {
        String start = dish.getSupplyStart();
        String end = dish.getSupplyEnd();
        if (start == null || start.isBlank() || end == null || end.isBlank()) {
            return true;
        }
        try {
            LocalTime startTime = LocalTime.parse(start);
            LocalTime endTime = LocalTime.parse(end);
            if (startTime.equals(endTime)) {
                return true;
            }
            LocalTime now = LocalTime.now();
            if (startTime.isBefore(endTime)) {
                return !now.isBefore(startTime) && !now.isAfter(endTime);
            }
            // 跨夜时段，例如 22:00-02:00
            return !now.isBefore(startTime) || !now.isAfter(endTime);
        } catch (Exception e) {
            return true;
        }
    }

    public String supplyText(Dish dish) {
        if (dish.getSupplyStart() == null || dish.getSupplyEnd() == null) {
            return "";
        }
        return dish.getSupplyStart() + "-" + dish.getSupplyEnd();
    }

    private int resolveOption(JsonNode root, String field, String rawName, List<String> textParts) {
        JsonNode options = root.get(field);
        if (options == null || !options.isArray() || options.size() == 0) {
            return 0;
        }
        String name = rawName == null ? "" : rawName.trim();
        JsonNode selected = null;
        for (JsonNode option : options) {
            if (option.path("name").asText().equals(name)) {
                selected = option;
                break;
            }
        }
        if (selected == null) {
            if (name.isEmpty()) {
                selected = options.get(0);
            } else {
                throw new ApiException(400, "规格不合法：" + name);
            }
        }
        String firstName = options.get(0).path("name").asText();
        String selectedName = selected.path("name").asText();
        if (!selectedName.equals(firstName)) {
            textParts.add(selectedName);
        }
        return selected.path("delta").asInt(0);
    }

    private JsonNode readSpecs(Dish dish) {
        String raw = dish.getSpecs();
        try {
            return objectMapper.readTree(raw == null || raw.isBlank() ? DEFAULT_SPECS : raw);
        } catch (Exception e) {
            throw new ApiException(500, "菜品规格配置异常");
        }
    }
}
