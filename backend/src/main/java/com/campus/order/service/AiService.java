package com.campus.order.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import com.campus.order.entity.Dish;
import com.campus.order.repository.DishRepository;

/**
 * AI 对话服务：多轮上下文、预算/忌口提示、下单草稿；失败时回退本地关键词回复。
 * API Key 只从环境变量 AI_API_KEY 读取，不写入代码与前端。
 */
@Service
public class AiService {

    private static final Pattern COUNT_PATTERN = Pattern.compile("(\\d+)\\s*份");
    private static final Pattern BUDGET_PATTERN = Pattern.compile("(\\d+)");

    private final DishRepository dishRepository;
    private final RestClient restClient;
    private final String apiKey;
    private final String model;

    public AiService(
            DishRepository dishRepository,
            @Value("${ai.base-url:https://api.siliconflow.cn/v1}") String baseUrl,
            @Value("${ai.api-key:}") String apiKey,
            @Value("${ai.model:deepseek-ai/DeepSeek-V3.2}") String model) {
        this.dishRepository = dishRepository;
        this.apiKey = apiKey;
        this.model = model;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(20000);
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    /**
     * 多轮对话
     * @param message 当前用户消息
     * @param history 最近对话（role: user/assistant, content）
     */
    public Map<String, Object> chat(String message, List<Map<String, String>> history) {
        List<Dish> dishes = dishRepository.findAllByOrderByIdAsc().stream()
                .filter(dish -> !Boolean.FALSE.equals(dish.getActive()))
                .filter(dish -> !Boolean.TRUE.equals(dish.getDeleted()))
                .toList();

        String text;
        if (apiKey == null || apiKey.isBlank()) {
            text = fallback(message, dishes);
        } else {
            try {
                text = callModel(message, history, dishes);
            } catch (Exception e) {
                text = fallback(message, dishes);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("text", text);

        // 回复里提到的所有菜（按出现顺序，最多 4 个），前端渲染成多张可加购卡片
        List<Dish> mentioned = sortedMentioned(text, dishes);
        if (!mentioned.isEmpty()) {
            result.put("dishes", mentioned.size() > 4 ? mentioned.subList(0, 4) : mentioned);
            result.put("dish", mentioned.get(0));
        }

        Map<String, Object> order = buildOrderDraft(message, text, dishes);
        if (order != null) {
            result.put("order", order);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private String callModel(String message, List<Map<String, String>> history, List<Dish> dishes) {
        StringBuilder menu = new StringBuilder();
        for (Dish dish : dishes) {
            int stock = dish.getStock() == null ? 0 : dish.getStock();
            int sales = dish.getSales() == null ? 0 : dish.getSales();
            menu.append("- ").append(dish.getName())
                    .append(" ¥").append(dish.getPrice())
                    .append("（库存 ").append(stock).append("，销量 ").append(sales).append("）")
                    .append("：").append(dish.getDescription()).append("\n");
        }

        String system = """
                你是"校园点餐助手"，帮同学点餐和回答价格问题。
                菜单（只能推荐这些菜，价格不可改动）：
                %s
                规则：
                1. 回答不超过 120 字，口语化、亲切。
                2. 推荐时给出 3 个候选菜，使用完整菜名，每道菜用一句话说明特点；用户要套餐时给出主食加小菜（可再配饮品）的搭配。
                3. 订单相关：引导同学到购物车页右上角「我的订单」查看状态或取消订单；不要编造订单内容。
                4. 不回答菜单以外的问题，礼貌引导回点餐。
                5. 不要输出 JSON、Markdown、表情符号。
                6. 用户提到预算时，只推荐不高于预算的菜；提到忌口或不吃辣时避开对应口味并说明。
                7. 库存为 0 的菜不要推荐；用户明确要下单时，用一句话确认菜名和数量，不要编造订单号。
                """.formatted(menu);

        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", system));
        if (history != null) {
            for (Map<String, String> item : history) {
                String role = item.get("role");
                String content = item.get("content");
                if (content == null || content.isBlank()) {
                    continue;
                }
                if (!"user".equals(role) && !"assistant".equals(role)) {
                    continue;
                }
                messages.add(Map.of("role", role, "content", content));
            }
        }
        messages.add(Map.of("role", "user", "content", message));

        Map<String, Object> body = Map.of(
                "model", model,
                "messages", messages,
                "temperature", 0.7,
                "max_tokens", 300);

        Map<String, Object> response = restClient.post()
                .uri("/chat/completions")
                .header("Authorization", "Bearer " + apiKey)
                .body(body)
                .retrieve()
                .body(Map.class);

        List<Map<String, Object>> choices = (List<Map<String, Object>>) response.get("choices");
        Map<String, Object> messageNode = (Map<String, Object>) choices.get(0).get("message");
        return ((String) messageNode.get("content")).trim();
    }

    /** 识别下单意图，返回确认草稿（不直接创建订单）；套餐会返回多个菜品 */
    private Map<String, Object> buildOrderDraft(String message, String reply, List<Dish> dishes) {
        boolean intent = message.matches(".*(帮我点|来一份|点一份|要一份|下单|加到购物车|套餐|搭配|组合).*");
        if (!intent) {
            return null;
        }
        boolean combo = message.matches(".*(套餐|搭配|组合|一套).*");
        int budget = extractBudget(message);

        List<Dish> candidates = new ArrayList<>();
        for (Dish dish : sortedMentioned(reply, dishes)) {
            int stock = dish.getStock() == null ? 0 : dish.getStock();
            if (stock <= 0) {
                continue;
            }
            if (combo && budget > 0) {
                int sum = candidates.stream().mapToInt(Dish::getPrice).sum();
                if (!candidates.isEmpty() && sum + dish.getPrice() > budget) {
                    continue;
                }
            }
            candidates.add(dish);
            if (!combo || candidates.size() >= 3) {
                break;
            }
        }
        // 回复里没有菜名时，回退到消息里直接提到的菜
        if (candidates.isEmpty()) {
            dishes.stream()
                    .filter(dish -> message.contains(dish.getName()))
                    .filter(dish -> dish.getStock() != null && dish.getStock() > 0)
                    .findFirst()
                    .ifPresent(candidates::add);
        }
        if (candidates.isEmpty()) {
            return null;
        }

        Map<String, Object> order = new LinkedHashMap<>();
        if (combo && candidates.size() > 1) {
            List<Map<String, Object>> items = new ArrayList<>();
            int total = 0;
            for (Dish dish : candidates) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("dish", dish);
                item.put("count", 1);
                item.put("specKey", "default");
                items.add(item);
                total += dish.getPrice();
            }
            order.put("items", items);
            order.put("totalPrice", total);
            order.put("dish", candidates.get(0));
            order.put("count", 1);
            order.put("specKey", "default");
            return order;
        }

        Dish only = candidates.get(0);
        int stock = only.getStock() == null ? 0 : only.getStock();
        int count = 1;
        Matcher matcher = COUNT_PATTERN.matcher(message);
        if (matcher.find()) {
            count = Math.max(1, Math.min(Integer.parseInt(matcher.group(1)), stock));
        }
        order.put("dish", only);
        order.put("count", count);
        order.put("specKey", "default");
        return order;
    }

    /** 回复中出现的菜品，按出现先后排序（用于多卡片推荐） */
    private List<Dish> sortedMentioned(String reply, List<Dish> dishes) {
        List<Dish> mentioned = new ArrayList<>(dishes.stream()
                .filter(dish -> reply.contains(dish.getName()))
                .toList());
        mentioned.sort(Comparator.comparingInt(dish -> reply.indexOf(dish.getName())));
        return mentioned;
    }

    /** 从消息里提取预算数字，例如「预算 20 元」 */
    private int extractBudget(String message) {
        Matcher matcher = Pattern.compile("(\\d+)\\s*元").matcher(message);
        if (matcher.find()) {
            return Integer.parseInt(matcher.group(1));
        }
        if (message.contains("预算")) {
            Matcher plain = BUDGET_PATTERN.matcher(message);
            if (plain.find()) {
                return Integer.parseInt(plain.group(1));
            }
        }
        return 0;
    }

    /** 本地关键词回复（无密钥或模型不可用时使用） */
    private String fallback(String message, List<Dish> dishes) {
        Matcher budgetMatcher = BUDGET_PATTERN.matcher(message);
        if (message.contains("预算") && budgetMatcher.find()) {
            int budget = Integer.parseInt(budgetMatcher.group(1));
            List<Dish> affordable = dishes.stream()
                    .filter(dish -> dish.getPrice() <= budget)
                    .filter(dish -> dish.getStock() == null || dish.getStock() > 0)
                    .limit(3)
                    .toList();
            if (!affordable.isEmpty()) {
                String names = affordable.stream()
                        .map(dish -> dish.getName() + " ¥" + dish.getPrice())
                        .reduce((a, b) -> a + "、" + b)
                        .orElse("");
                return budget + " 元以内可以选这几款：" + names + "。想搭配成套餐也可以直接说。";
            }
            return "预算内暂时没有合适的菜，可以看看小份或小菜。";
        }
        if (message.contains("茄子") && hasDish(dishes, "鱼香茄子饭")) {
            return "给你找到鱼香茄子饭 ¥12，要加进购物车吗？";
        }
        if ((message.contains("番茄") || message.contains("鸡蛋面")) && hasDish(dishes, "番茄鸡蛋面")) {
            return "番茄鸡蛋面 ¥10，鲜番茄配手工面。";
        }
        if (message.contains("鸡腿") && hasDish(dishes, "照烧鸡腿饭")) {
            return "照烧鸡腿饭 ¥16，配西兰花。";
        }
        if ((message.contains("青菜") || message.contains("小菜")) && hasDish(dishes, "蒜蓉小青菜")) {
            return "蒜蓉小青菜 ¥5，时令青菜。";
        }
        String names = dishes.stream().map(Dish::getName).reduce((a, b) -> a + "、" + b).orElse("暂无在售菜品");
        return "我暂时只认识菜单里的这些菜：" + names + "。你可以说菜名，或直接问价格。";
    }

    private boolean hasDish(List<Dish> dishes, String name) {
        return dishes.stream().anyMatch(dish -> name.equals(dish.getName()));
    }
}
