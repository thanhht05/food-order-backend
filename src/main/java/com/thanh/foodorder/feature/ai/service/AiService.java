package com.thanh.foodorder.feature.ai.service;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import com.thanh.foodorder.feature.ai.dto.AiChatResponse;
import com.thanh.foodorder.feature.ai.dto.ProductAiResponse;
import com.thanh.foodorder.feature.ai.tool.FoodOrderTools;
import com.thanh.foodorder.feature.product.domain.Product;
import com.thanh.foodorder.feature.product.repository.ProductRepository;

import lombok.extern.log4j.Log4j2;

/**
 * Orchestrates food recommendation chat using Spring AI tool calling.
 */
@Service
@Log4j2
public class AiService {

    private static final int MAX_RECOMMENDED_PRODUCTS = 4;
    private static final String FALLBACK_ERROR_MESSAGE = "Xin lỗi, hệ thống tư vấn hiện đang bận. Vui lòng thử lại sau!";

    // Matches the trailing product ID marker emitted by the assistant, e.g. [PRODUCT_IDS: 1, 7, 9]
    private static final Pattern PRODUCT_IDS_PATTERN = Pattern.compile("(?i)\\[PRODUCT_IDS:\\s*([^\\]]*)\\]");

    private static final String USER_PROMPT_TEMPLATE = """
            Yêu cầu của khách hàng:
            {userMessage}

            Hướng dẫn trả lời:
            - Nếu khách hỏi về món ăn, hãy gọi các công cụ có sẵn để tra cứu món thật trong hệ thống rồi tư vấn bằng văn bản tiếng Việt bình thường (KHÔNG trả về JSON, KHÔNG gọi công cụ nào ngoài các công cụ đã cung cấp).
            - Ở dòng cuối cùng của câu trả lời, luôn ghi đúng 1 dòng theo mẫu: [PRODUCT_IDS: id1, id2] chứa tối đa 4 ID sản phẩm thật mà bạn vừa gợi ý (nếu không gợi ý món nào thì ghi [PRODUCT_IDS:]).
            """;

    private final ChatClient chatClient;
    private final FoodOrderTools foodOrderTools;
    private final ProductRepository productRepository;

    public AiService(
            ChatClient foodOrderChatClient,
            FoodOrderTools foodOrderTools,
            ProductRepository productRepository) {
        this.chatClient = foodOrderChatClient;
        this.foodOrderTools = foodOrderTools;
        this.productRepository = productRepository;
    }

    public AiChatResponse getChatResponse(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return new AiChatResponse(
                    "Bạn hãy nhập món ăn hoặc nhu cầu bạn muốn tìm để Shop của chúng tôi tư vấn nhé!",
                    List.of());
        }

        try {
            String rawContent = chatClient.prompt()
                    .user(u -> u.text(USER_PROMPT_TEMPLATE)
                            .param("userMessage", userMessage.trim()))
                    .tools(foodOrderTools)
                    .call()
                    .content();

            if (rawContent == null || rawContent.isBlank()) {
                return new AiChatResponse(FALLBACK_ERROR_MESSAGE, List.of());
            }

            return parseAgentResponse(rawContent);
        } catch (Exception e) {
            log.error("Failed to generate AI recommendation response", e);
            return new AiChatResponse(FALLBACK_ERROR_MESSAGE, List.of());
        }
    }

    private AiChatResponse parseAgentResponse(String rawContent) {
        Matcher matcher = PRODUCT_IDS_PATTERN.matcher(rawContent);
        List<Long> productIds = List.of();

        if (matcher.find()) {
            productIds = extractProductIds(matcher.group(1));
        }

        String cleanedMessage = PRODUCT_IDS_PATTERN.matcher(rawContent).replaceAll("").trim();
        if (cleanedMessage.isEmpty()) {
            cleanedMessage = rawContent.trim();
        }

        List<ProductAiResponse> products = resolveProducts(productIds);
        return new AiChatResponse(cleanedMessage, products);
    }

    private List<Long> extractProductIds(String rawIds) {
        if (rawIds == null || rawIds.isBlank()) {
            return List.of();
        }
        return Arrays.stream(rawIds.split(","))
                .map(String::trim)
                .map(this::tryParseLong)
                .filter(Objects::nonNull)
                .distinct()
                .limit(MAX_RECOMMENDED_PRODUCTS)
                .toList();
    }

    private Long tryParseLong(String token) {
        if (token.isEmpty()) {
            return null;
        }
        try {
            return Long.parseLong(token);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private List<ProductAiResponse> resolveProducts(List<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return List.of();
        }

        Map<Long, Product> productsById = productRepository.findAllWithImagesByIdIn(productIds)
                .stream()
                .collect(Collectors.toMap(Product::getId, Function.identity(), (first, second) -> first));

        return productIds.stream()
                .map(productsById::get)
                .filter(Objects::nonNull)
                .map(this::toProductAiResponse)
                .toList();
    }

    private ProductAiResponse toProductAiResponse(Product product) {
        String imageName = (product.getLstImg() == null || product.getLstImg().isEmpty())
                ? null
                : product.getLstImg().get(0).getImgName();
        return new ProductAiResponse(
                product.getId(),
                product.getName(),
                product.getPrice(),
                imageName);
    }
}
