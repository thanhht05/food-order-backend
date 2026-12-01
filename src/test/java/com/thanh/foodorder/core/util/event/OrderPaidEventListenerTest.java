package com.thanh.foodorder.core.util.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import com.thanh.foodorder.feature.order.domain.Order;
import com.thanh.foodorder.feature.order.domain.OrderDetail;
import com.thanh.foodorder.feature.order.service.EmailService;
import com.thanh.foodorder.feature.product.domain.Product;
import com.thanh.foodorder.feature.user.domain.User;

@ExtendWith(MockitoExtension.class)
class OrderPaidEventListenerTest {

    @Mock
    private SimpMessagingTemplate messagingTemplate;

    @Mock
    private EmailService emailService;

    private OrderPaidEventListener listener;

    @BeforeEach
    void setUp() {
        listener = new OrderPaidEventListener(messagingTemplate, emailService);
    }

    @Test
    void handle_buildsInvoiceWithPerItemLineTotalsAndDelegatesToAsyncEmailService() {
        User user = new User();
        user.setEmail("buyer@example.com");
        user.setFullName("Nguyen Van A");

        Product chicken = Product.builder().id(1L).name("Gà rán").build();
        Product tea = Product.builder().id(2L).name("Trà đào").build();

        OrderDetail item1 = OrderDetail.builder()
                .product(chicken)
                .quantity(2)
                .price(new BigDecimal("45000"))
                .build();
        OrderDetail item2 = OrderDetail.builder()
                .product(tea)
                .quantity(1)
                .price(new BigDecimal("25000"))
                .build();

        Order order = new Order();
        order.setId(42L);
        order.setUser(user);
        order.setTotalPrice(new BigDecimal("115000"));
        order.setOrderDetails(List.of(item1, item2));

        listener.handle(new OrderPaidEvent(order));

        ArgumentCaptor<String> htmlCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendOrderInvoiceEmail(
                eq("buyer@example.com"),
                eq("Invoice #42"),
                htmlCaptor.capture());

        String html = htmlCaptor.getValue();
        assertThat(html).contains("Nguyen Van A");
        assertThat(html).contains("#42");
        assertThat(html).contains("Gà rán");
        assertThat(html).contains("90.000đ");
        assertThat(html).contains("Trà đào");
        assertThat(html).contains("25.000đ");
        assertThat(html).contains("115.000đ");
    }
}
