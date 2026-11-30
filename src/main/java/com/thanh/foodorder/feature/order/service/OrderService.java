package com.thanh.foodorder.feature.order.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.extern.log4j.Log4j2;
import vn.payos.model.v2.paymentRequests.CreatePaymentLinkResponse;
import vn.payos.model.webhooks.WebhookData;
import com.thanh.foodorder.core.util.event.OrderCreatedEvent;
import com.thanh.foodorder.core.util.event.OrderPaidEvent;
import com.thanh.foodorder.core.util.exception.CommonException;
import com.thanh.foodorder.core.util.exception.ErrorCode;
import com.thanh.foodorder.core.util.JwtUtil;
import com.thanh.foodorder.feature.cart.domain.CartDetail;
import com.thanh.foodorder.feature.cart.repository.CartDetailRepository;
import com.thanh.foodorder.feature.order.domain.Order;
import com.thanh.foodorder.feature.order.domain.OrderDetail;
import com.thanh.foodorder.feature.order.dto.AdminOrderResponseDTO;
import com.thanh.foodorder.feature.order.dto.CheckoutRequestDTO;
import com.thanh.foodorder.feature.order.dto.CreateOrderData;
import com.thanh.foodorder.feature.order.dto.OrderHistoryDTO;
import com.thanh.foodorder.feature.order.dto.OrderHistoryProjection;
import com.thanh.foodorder.feature.order.dto.OrderItemDTO;
import com.thanh.foodorder.feature.order.dto.OrderResponseDTO;
import com.thanh.foodorder.feature.order.enums.OrderStatus;
import com.thanh.foodorder.feature.order.enums.PaymentStatus;
import com.thanh.foodorder.feature.order.repository.OrderDetailRepository;
import com.thanh.foodorder.feature.order.repository.OrderRepository;
import com.thanh.foodorder.feature.order.specification.OrderSpecification;
import com.thanh.foodorder.feature.product.repository.ProductRepository;
import com.thanh.foodorder.feature.user.domain.Address;
import com.thanh.foodorder.feature.user.domain.User;
import com.thanh.foodorder.feature.user.service.UserService;
import com.thanh.foodorder.feature.voucher.domain.Voucher;
import com.thanh.foodorder.feature.voucher.service.VoucherService;

@Service
@Log4j2
public class OrderService {

    private final VoucherService voucherService;
    private final OrderRepository orderRepository;
    private final CartDetailRepository cartDetailRepository;
    private final OrderDetailRepository orderDetailRepository;
    private final ProductRepository productRepository;
    private final UserService userService;
    private final ApplicationEventPublisher eventPublisher;

    public OrderService(OrderRepository orderRepository, CartDetailRepository cartDetailRepository,
            OrderDetailRepository orderDetailRepository, ProductRepository productRepository,
            VoucherService voucherService, UserService userService,
            ApplicationEventPublisher eventPublisher) {
        this.orderRepository = orderRepository;
        this.voucherService = voucherService;
        this.cartDetailRepository = cartDetailRepository;
        this.orderDetailRepository = orderDetailRepository;
        this.productRepository = productRepository;

        this.userService = userService;
        this.eventPublisher = eventPublisher;

    }

    public List<AdminOrderResponseDTO> getAllOrder(OrderStatus orderStatus) {
        Specification<Order> spec = Specification.allOf(OrderSpecification.hasStatus(orderStatus));
        List<Order> lstOrders = this.orderRepository.findAll(spec);
        List<AdminOrderResponseDTO> res = new ArrayList<>();

        for (Order od : lstOrders) {
            AdminOrderResponseDTO item = AdminOrderResponseDTO.from(od);
            res.add(item);
        }

        return res;
    }

    public Order getOrderById(Long id) {

        return this.orderRepository.findById(id).orElseThrow(() -> {
            log.warn("Order with id: {} not found", id);
            return new CommonException(ErrorCode.ORDER_NOT_FOUND, "Order with id " + id + " not found");
        });

    }

    public Order getOrderByOrderCode(Long orderCode) {
        return orderRepository.findByOrderCode(orderCode).orElseThrow(() -> {
            log.warn("Order with order code: {} not found", orderCode);
            return new CommonException(ErrorCode.ORDER_NOT_FOUND, "Order order code " + orderCode + " not found");

        });

    }

    private boolean isPayment(Order order) {
        return order.getPaymentStatus() == PaymentStatus.PAID;
    }

    @Transactional
    public void handleCreatePaymetLink(Order order, Long orderCode, CreatePaymentLinkResponse data) {

        order.setOrderCode(orderCode);
        order.setPaymentLinkId(data.getPaymentLinkId());
        order.setPaymentStatus(PaymentStatus.PENDING);
        order.setExpiredAt(data.getExpiredAt());

        save(order);
    }

    @Transactional
    public void handlePayment(Long orderCode, WebhookData data) {

        // 1. PayOS test webhook check (during URL verification on my.payos.vn)
        if (orderCode == null || orderCode == 123L
                || (data != null && data.getDescription() != null
                        && (data.getDescription().toLowerCase().contains("thu nghiem")
                                || data.getDescription().toLowerCase().contains("thử nghiệm")
                                || data.getDescription().toLowerCase().contains("test")))) {
            log.info("Received PayOS test webhook: orderCode={}", orderCode);
            return;
        }

        // 2. Safely look up and lock order by orderCode to serialize concurrent PayOS webhooks
        Optional<Order> orderOpt = orderRepository.findByOrderCodeForUpdate(orderCode);
        if (orderOpt.isEmpty()) {
            log.warn("PayOS webhook orderCode not found in DB: {}", orderCode);
            return;
        }

        Order order = orderOpt.get();

        // 3. Idempotent check: if already paid, acknowledge and return
        if (isPayment(order)) {
            log.info("Order with orderCode: {} is already paid", orderCode);
            return;
        }

        // 4. Verify transaction amount
        if (order.getTotalPrice().longValue() != data.getAmount()) {
            throw new CommonException(ErrorCode.ORDER_PRICE_INVALID);
        }

        // 5. Update order payment status
        order.setPaymentStatus(PaymentStatus.PAID);
        order.setOrderStatus(OrderStatus.CONFIRMED);

        Order orderSaved = this.orderRepository.save(order);
        eventPublisher.publishEvent(
                new OrderPaidEvent(orderSaved));
        clearCart(order);
    }

    public Order getOrderByPaymentLink(String id) {
        return orderRepository.findByPaymentLinkId(id).orElseThrow(() -> {
            log.warn("Order with paymentLinkId: {} not found", id);
            return new CommonException(ErrorCode.ORDER_NOT_FOUND, "Order with " + id + " not found");

        });
    }

    @Transactional
    public void handelCancelPayment(Long id) {
        Order order = getOrderByOrderCode(id);

        order.setOrderStatus(OrderStatus.CANCELLED);
        order.setPaymentStatus(PaymentStatus.CANCELLED);

        this.orderRepository.save(order);
    }

    public void save(Order order) {
        this.orderRepository.save(order);
    }

    public OrderResponseDTO getOrderDetail(Long id) {
        Order order = getOrderById(id);
        List<OrderDetail> orderDetails = this.orderDetailRepository.findByOrderIdWithProduct(id);

        OrderResponseDTO res = mapToOrderResponseDTO(order, orderDetails);
        return res;
    }

    private OrderResponseDTO mapToOrderResponseDTO(
            Order order,
            List<OrderDetail> orderDetails) {

        // Order items
        List<OrderItemDTO> items = new ArrayList<>();

        for (OrderDetail od : orderDetails) {
            OrderItemDTO itemDTO = OrderItemDTO.builder()
                    .productId(od.getProduct().getId())
                    .productName(od.getProduct().getName())
                    .quantity(od.getQuantity())
                    .price(od.getPrice())
                    .build();

            items.add(itemDTO);

        }

        return OrderResponseDTO.builder()
                .orderId(order.getId())
                .orderDate(order.getOrderDate())
                .status(order.getOrderStatus().name())
                .totalPrice(order.getTotalPrice())
                .discount(order.getDiscount())
                .paymentStatus(order.getPaymentStatus())
                .customerName(order.getUser().getFullName())
                .email(order.getUser().getEmail())
                .address(order.getAddress())
                .items(items)
                .build();
    }

    private void validBeforePlaceOrder(User curUser, List<CartDetail> cartDetails) {

        // If no items are available for checkout, stop the process
        if (cartDetails.isEmpty()) {
            throw new CommonException(ErrorCode.NO_AVAILABLE_ITEMS);
        }

        // 2. Validate CartDetail ownership and quantity
        for (CartDetail cd : cartDetails) {

            // Check whether the cart detail belongs to the current user
            if (!cd.getCart().getUser().getId().equals(curUser.getId())) {
                throw new CommonException(ErrorCode.CART_ITEM_UNAUTHORIZED);
            }

            // Validate item quantity
            if (cd.getQuantity() <= 0) {
                throw new CommonException(ErrorCode.INVALID_ITEM_QUANTITY);
            }
        }
    }

    private BigDecimal caculateTotalPrice(List<CartDetail> cartDetails) {
        BigDecimal totalPrice = BigDecimal.ZERO;
        for (CartDetail cd : cartDetails) {
            BigDecimal amount = cd.getPrice().multiply(BigDecimal.valueOf(cd.getQuantity()));
            totalPrice = totalPrice.add(amount);
        }
        return totalPrice;
    }

    public void updateSoldQuantity(CartDetail cd) {
        cd.getProduct().setSold(cd.getProduct().getSold() + 1);
    }

    @Transactional
    public OrderResponseDTO placeOrder(CheckoutRequestDTO dto, User curUser) {
        String idempotencyKey = (dto.getIdempotencyKey() != null && !dto.getIdempotencyKey().isBlank())
                ? dto.getIdempotencyKey().trim()
                : null;

        // 0. Idempotency check: return existing order if the same checkout request is retried
        if (idempotencyKey != null) {
            Optional<Order> existingOrder = orderRepository.findByIdempotencyKey(idempotencyKey);
            if (existingOrder.isPresent() && existingOrder.get().getUser().getId().equals(curUser.getId())) {
                Order order = existingOrder.get();
                List<OrderDetail> existingDetails = orderDetailRepository.findByOrderIdWithProduct(order.getId());
                return mapToOrderResponseDTO(order, existingDetails);
            }
        }

        // Lock selected cart details to prevent concurrent double-submit from the same cart
        List<CartDetail> cartDetails = cartDetailRepository.findByIdInForUpdate(dto.getCartDetailIds());

        // 1. Validate again
        validBeforePlaceOrder(curUser, cartDetails);

        // 2. Caculate price
        BigDecimal totalPrice = caculateTotalPrice(cartDetails);

        Voucher voucher = null;
        BigDecimal discount = BigDecimal.ZERO;

        if (dto.getVoucherCode() != null) {

            voucher = voucherService.getVoucherByCode(dto.getVoucherCode());
            voucherService.checkVoucherBeforeApply(voucher, curUser);
            // Discount amount = MIN(percentage discount, maxDiscount)
            discount = totalPrice // 600.000
                    .multiply(BigDecimal.valueOf(voucher.getPercentDiscount())) // 600.000 * 50 = 30.000.000
                    .divide(BigDecimal.valueOf(100)) // 30.000.000 / 100 = 300.000
                    .min(voucher.getMaxDiscount()); // maxDiscount = 100.000 => MIN(300.000, 100.000) =>
                                                    // 100.000=>discount = 100.000
            // Atomically consume one voucher usage to prevent oversubscription
            voucherService.consumeVoucherUsage(voucher);
        }

        // 2.5 Atomically reserve inventory in consistent product ID order to prevent deadlocks
        List<CartDetail> sortedCartDetails = new ArrayList<>(cartDetails);
        sortedCartDetails.sort(Comparator.comparing(cd -> cd.getProduct().getId()));
        for (CartDetail cd : sortedCartDetails) {
            int updated = productRepository.decreaseStock(cd.getProduct().getId(), cd.getQuantity());
            if (updated == 0) {
                throw new CommonException(ErrorCode.PRODUCT_OUT_OF_STOCK,
                        "Product " + cd.getProduct().getId() + " does not have enough stock");
            }
        }

        // 3. Create Order

        Address address = Address.builder()
                .recipientName(dto.getShippingAddress().getRecipientName())
                .phone(dto.getShippingAddress().getPhone())
                .province(dto.getShippingAddress().getProvince())
                .ward(dto.getShippingAddress().getWard())
                .addressDetail(dto.getShippingAddress().getAddressDetail())
                .build();

        CreateOrderData data = CreateOrderData.builder()
                .user(curUser)
                .orderDate(LocalDateTime.now())
                .totalPrice(totalPrice)
                .discount(discount)
                .orderStatus(OrderStatus.PENDING)
                .paymentStatus(PaymentStatus.UNPAID)
                .paymentMethod(dto.getPaymentMethod())
                .voucher(voucher)
                .note(dto.getNote() != null ? dto.getNote() : "")
                .address(address)
                .idempotencyKey(idempotencyKey)
                .build();

        Order order = createOrder(data);
        Order orderSaved = orderRepository.save(order);

        // 4. Create OrderDetail

        List<OrderDetail> savedOrderDetails = createOrderDetal(orderSaved, cartDetails, dto.getNote());
        orderSaved.setOrderDetails(savedOrderDetails);

        // Clear cart details upon order creation for all payment methods
        cartDetailRepository.deleteAll(cartDetails);
        eventPublisher.publishEvent(
                new OrderCreatedEvent(orderSaved));

        return mapToOrderResponseDTO(order, savedOrderDetails);
    }

    private Order createOrder(CreateOrderData data) {
        Order order = new Order();

        order.setUser(data.getUser());
        order.setOrderDate(data.getOrderDate());
        order.setTotalPrice(data.getTotalPrice());
        order.setDiscount(data.getDiscount());
        order.setOrderStatus(data.getOrderStatus());
        order.setPaymentStatus(data.getPaymentStatus());
        order.setVoucher(data.getVoucher());
        order.setNote(data.getNote());
        order.setAddress(data.getAddress());
        order.setPaymentMethod(data.getPaymentMethod());
        order.setIdempotencyKey(data.getIdempotencyKey());

        return order;
    }

    private List<OrderDetail> createOrderDetal(Order orderSaved, List<CartDetail> cartDetails, String note) {
        List<OrderDetail> orderDetailsToSave = new ArrayList<>();
        // 4. Create OrderDetail
        for (CartDetail cd : cartDetails) {
            OrderDetail od = OrderDetail.builder()
                    .order(orderSaved)
                    .product(cd.getProduct())
                    .quantity(cd.getQuantity())
                    .price(cd.getPrice())
                    .note(note).build();

            orderDetailsToSave.add(od);
        }
        return orderDetailRepository.saveAll(orderDetailsToSave);
    }

    public void clearCart(Order order) {

        List<Long> productIds = order.getOrderDetails()
                .stream()
                .map(detail -> detail.getProduct().getId())
                .toList();

        Long userId = order.getUser().getId();

        cartDetailRepository.deleteByCartUserIdAndProductIdIn(userId, productIds);
    }

    @Transactional
    public OrderResponseDTO updateOrder(Order order) {
        Order orderDb = getOrderById(order.getId());

        orderDb.setOrderStatus(order.getOrderStatus());

        this.orderRepository.save(orderDb);

        List<OrderDetail> odDetails = this.orderDetailRepository.findByOrderId(orderDb.getId());

        return mapToOrderResponseDTO(orderDb, odDetails);
    }

    // get order history

    public OrderHistoryDTO getOrderHistoryByUser() {

        String email = JwtUtil.getCurrentUserLogin()
                .orElseThrow();

        User user = userService.getUserByEmail(email);

        List<OrderHistoryProjection> rows = orderRepository.findOrderHistoryByUserId(user.getId());

        OrderHistoryDTO response = new OrderHistoryDTO();

        response.setUserId(user.getId());
        response.setFullName(user.getFullName());
        response.setCartId(user.getCart().getId());

        if (rows.isEmpty()) {
            response.setOrderInfo(new ArrayList<>());
            return response;
        }

        Map<Long, OrderHistoryDTO.OrderInfo> orderMap = new LinkedHashMap<>();

        for (OrderHistoryProjection row : rows) {

            OrderHistoryDTO.OrderInfo order = orderMap.computeIfAbsent(
                    row.getOrderId(),
                    id -> {

                        OrderHistoryDTO.OrderInfo dto = new OrderHistoryDTO.OrderInfo();

                        dto.setOrderId(row.getOrderId());
                        dto.setOrderDate(row.getOrderDate());
                        dto.setOrderStatus(
                                OrderStatus.valueOf(
                                        row.getOrderStatus()));

                        dto.setTotalPrice(row.getTotalPrice());
                        dto.setPaymentMethod(row.getPaymentMethod());
                        // dto.setPaymentStatus(PaymentStatus.valueOf(row.getPaymentStatus()));
                        dto.setPaymentStatus(PaymentStatus.valueOf(row.getPaymentStatus()));
                        dto.setAddressDetail(row.getAddressDetail());
                        dto.setPhone(row.getPhone());
                        dto.setProvince(row.getProvince());
                        dto.setWard(row.getWard());
                        dto.setRecipientName(row.getRecipientName());
                        dto.setPaymentLinkId(row.getPaymentLinkId());

                        dto.setProducts(new ArrayList<>());

                        return dto;
                    });

            OrderHistoryDTO.ProductInsideOrder product = new OrderHistoryDTO.ProductInsideOrder();

            product.setProductId(row.getProductId());
            product.setProductName(row.getProductName());
            product.setPrice(row.getPrice());
            product.setQuantity(row.getQuantity());
            product.setImg(row.getImg());

            order.getProducts().add(product);
        }

        response.setOrderInfo(
                new ArrayList<>(orderMap.values()));

        return response;
    }

}
