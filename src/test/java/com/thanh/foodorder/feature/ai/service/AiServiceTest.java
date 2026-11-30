package com.thanh.foodorder.feature.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;

import com.thanh.foodorder.feature.ai.dto.AiChatResponse;
import com.thanh.foodorder.feature.ai.dto.ProductAiResponse;
import com.thanh.foodorder.feature.ai.tool.FoodOrderTools;
import com.thanh.foodorder.feature.product.domain.Product;
import com.thanh.foodorder.feature.product.domain.ProductImage;
import com.thanh.foodorder.feature.product.repository.ProductRepository;

@ExtendWith(MockitoExtension.class)
class AiServiceTest {

    @Mock
    private ChatClient chatClient;

    @Mock
    private FoodOrderTools foodOrderTools;

    @Mock
    private ProductRepository productRepository;

    private AiService aiService;

    @BeforeEach
    void setUp() {
        aiService = new AiService(chatClient, foodOrderTools, productRepository);
    }

    @Test
    void getChatResponse_blankMessage_returnsPromptWithoutCallingLlm() {
        AiChatResponse response = aiService.getChatResponse("   ");

        assertThat(response.message()).contains("nhập món ăn");
        assertThat(response.products()).isEmpty();
        verifyNoInteractions(chatClient, productRepository);
    }

    @Test
    void getChatResponse_withProductIdsMarker_stripsMarkerPreservesOrderAndMapsImages() {
        stubChatClientResponse("""
                Shop của chúng tôi gợi ý cho bạn 2 món cực hợp trời mưa!
                [PRODUCT_IDS: 2, 1, 2, 999]
                """);

        ProductImage img1 = new ProductImage();
        img1.setImgName("ga-cay.jpg");

        Product p1 = Product.builder()
                .id(1L)
                .name("Gà cay phô mai")
                .price(new BigDecimal("75000"))
                .lstImg(List.of(img1))
                .build();

        Product p2 = Product.builder()
                .id(2L)
                .name("Lẩu mini thái")
                .price(new BigDecimal("80000"))
                .lstImg(List.of())
                .build();

        when(productRepository.findAllWithImagesByIdIn(List.of(2L, 1L, 999L)))
                .thenReturn(List.of(p1, p2));

        AiChatResponse response = aiService.getChatResponse("Trời mưa ăn gì ấm bụng?");

        assertThat(response.message()).isEqualTo("Shop của chúng tôi gợi ý cho bạn 2 món cực hợp trời mưa!");
        assertThat(response.products()).containsExactly(
                new ProductAiResponse(2L, "Lẩu mini thái", new BigDecimal("80000"), null),
                new ProductAiResponse(1L, "Gà cay phô mai", new BigDecimal("75000"), "ga-cay.jpg"));
    }

    @Test
    void getChatResponse_emptyOrMissingMarker_returnsCleanMessageWithNoProducts() {
        stubChatClientResponse("""
                Xin chào bạn! Bạn muốn Shop của chúng tôi gợi ý món gì hôm nay?
                [PRODUCT_IDS:]
                """);

        AiChatResponse response = aiService.getChatResponse("hello");

        assertThat(response.message()).isEqualTo("Xin chào bạn! Bạn muốn Shop của chúng tôi gợi ý món gì hôm nay?");
        assertThat(response.products()).isEmpty();
        verifyNoInteractions(productRepository);
    }

    @Test
    void getChatResponse_llmFailure_returnsGracefulErrorMessage() {
        when(chatClient.prompt()).thenThrow(new RuntimeException("Groq timeout"));

        AiChatResponse response = aiService.getChatResponse("Gợi ý món ngon");

        assertThat(response.message()).contains("hệ thống tư vấn hiện đang bận");
        assertThat(response.products()).isEmpty();
    }

    @SuppressWarnings("unchecked")
    private void stubChatClientResponse(String content) {
        ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec callResponseSpec = mock(ChatClient.CallResponseSpec.class);

        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.user(any(Consumer.class))).thenReturn(requestSpec);
        when(requestSpec.tools(foodOrderTools)).thenReturn(requestSpec);
        when(requestSpec.call()).thenReturn(callResponseSpec);
        when(callResponseSpec.content()).thenReturn(content);
    }
}
