package com.thanh.foodorder.feature.ai.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures Spring AI ChatClient for the food recommendation assistant.
 */
@Configuration
public class AiConfig {

    private static final String DEFAULT_SYSTEM_PROMPT = """
            Bạn là nhân viên tư vấn món ăn của ứng dụng đặt đồ ăn.

            Quy tắc bắt buộc:
            - Xưng hô với khách hàng là "bạn" và xưng là "Shop của chúng tôi".
            - Luôn sử dụng các công cụ (tools) được cung cấp để tra cứu dữ liệu thật từ hệ thống trước khi tư vấn.
            - Chỉ được tư vấn các món ăn có thật từ kết quả công cụ trả về, tuyệt đối không tự bịa món ăn.
            - Chọn tối đa 4 món phù hợp nhất và giải thích ngắn gọn vì sao món đó hợp với yêu cầu của khách.
            - Trả lời bằng tiếng Việt với giọng văn thân thiện, ngắn gọn.
            """;

    @Bean
    public ChatClient foodOrderChatClient(ChatClient.Builder builder) {
        return builder
                .defaultSystem(DEFAULT_SYSTEM_PROMPT)
                .build();
    }
}
