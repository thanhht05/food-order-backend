# Tài liệu chi tiết: Xử lý Race Condition trong dự án Food Order (Spring Boot + MySQL)

Tài liệu này tổng hợp các khái niệm cốt lõi về xử lý đồng thời (concurrency), phân tích rõ **nguyên nhân** và **cách fix chi tiết** cho 4 vấn đề Race Condition đã được khắc phục trong dự án.

---

## Phần 1: Các khái niệm nền tảng cần hiểu trước

### 1. Race Condition (Điều kiện tranh chấp) là gì?
Xảy ra khi **nhiều request chạy song song cùng đọc và sửa chung một dữ liệu** tại cùng thời điểm, dẫn đến kết quả cuối cùng bị sai lệch (bán vượt tồn kho, dùng vượt lượt voucher, tạo 2 đơn trùng nhau...).

### 2. Thao tác Nguyên tử (Atomic Operation) là gì?
Là một thao tác **không thể bị chia nhỏ hay chen ngang ở giữa**: hoặc chạy trọn vẹn 100%, hoặc không làm gì cả.
- **Không nguyên tử**: Java `SELECT` dữ liệu ra RAM → `if` kiểm tra → tính toán → `UPDATE` xuống DB. Ở giữa bước `SELECT` và `UPDATE`, request khác có thể chen vào đọc đúng giá trị cũ.
- **Nguyên tử**: Gộp cả "kiểm tra điều kiện" và "cập nhật" vào **1 câu lệnh SQL duy nhất** (`UPDATE ... WHERE quantity >= :qty`). MySQL tự khóa dòng đó trong lúc chạy câu lệnh, không ai chen ngang được.

### 3. Pessimistic Lock (`SELECT ... FOR UPDATE`) là gì?
Là cơ chế **khóa bi quan** ở tầng database: ngay khi Request 1 đọc dòng dữ liệu bằng `@Lock(LockModeType.PESSIMISTIC_WRITE)`, MySQL sẽ khóa độc quyền dòng đó lại cho đến khi Transaction của Request 1 `COMMIT` (hoặc `ROLLBACK`).
- Mọi Request 2 muốn đọc-khóa cùng dòng đó sẽ phải **đứng chờ** ở cửa.
- Khi Request 1 xong và nhả khóa, Request 2 mới được vào đọc **dữ liệu mới nhất đã commit**.

### 4. Deadlock (Khóa chết) là gì và vì sao phải `sort` theo ID?
Khi 2 Transaction cùng khóa nhiều dòng theo thứ tự ngược nhau:
```text
Đơn A giữ khóa Món #1, chờ Món #5 (đang bị B giữ)
Đơn B giữ khóa Món #5, chờ Món #1 (đang bị A giữ)
=> Cả 2 đứng chờ nhau mãi mãi -> MySQL buộc phải hủy 1 đơn (Deadlock)!
```
**Cách triệt tiêu**: Luôn **sắp xếp (sort) theo ID tăng dần (`#1` → `#5`)** trước khi khóa/update. Cả A và B đều phải xin khóa `#1` trước → không thể tạo thành vòng tròn chờ đợi.

### 5. Idempotency Key là gì?
Là một mã định danh duy nhất (UUID) do Frontend sinh ra cho **1 lần thao tác đặt hàng**.
- Nếu mạng lag khiến client gửi lại request (retry) hoặc người dùng bấm đúp, request thứ 2 vẫn mang **cùng `idempotencyKey`**.
- Backend kiểm tra thấy key này đã tạo đơn rồi → **trả về đúng đơn cũ**, tuyệt đối không tạo đơn thứ 2 hay trừ kho thêm lần nữa.

### 6. Vì sao KHÔNG dùng `synchronized` của Java để fix?
1. **Bẫy `synchronized` + `@Transactional`**: Spring Proxy chạy theo thứ tự `Mở Transaction → Vào synchronized → Trừ kho → Thoát synchronized → Commit DB`. Thread 2 có thể nhảy vào `synchronized` ngay trước khi Thread 1 kịp `Commit` nên vẫn đọc thấy dữ liệu cũ.
2. **Nghẽn cổ chai**: Khóa toàn bộ hàm khiến khách mua Gà rán và khách mua Trà đào (2 món khác nhau) cũng phải xếp hàng chờ nhau.
3. **Vô tác dụng khi chạy nhiều server**: `synchronized` chỉ khóa trong 1 JVM; khi scale ra 2 container backend thì không khóa được nhau.

---

## Phần 2: Chi tiết 4 vấn đề đã fix trong dự án

---

### Vấn đề 1: Tranh chấp tồn kho (`Product.quantity`, `Product.sold`) & lỗi trừ kho 2 lần

#### A. Nguyên nhân
1. **Read-Modify-Write không nguyên tử**: Code cũ đọc `p.getQuantity()` lên Java rồi mới `p.setQuantity(p.getQuantity() - qty)` và `setSold(sold + 1)`. Nếu món còn `quantity = 1` và 2 khách đặt cùng lúc:
   ```text
   Khách A đọc quantity = 1
   Khách B đọc quantity = 1   (chen ngang!)
   Khách A ghi quantity = 0
   Khách B ghi quantity = 0   --> Bán 2 phần dù quán chỉ có 1 phần!
   ```
2. **Trừ kho 2 lần**: `CartService.addProductsToCart` trừ `quantity` 1 lần khi thêm vào giỏ (nhưng xóa khỏi giỏ lại không hoàn), sau đó `OrderService.createOrderDetal` lại trừ thêm 1 lần nữa khi đặt hàng.

#### B. Cách fix đã áp dụng
- **Bước 1**: Tạo câu lệnh **Atomic Conditional UPDATE** trong `ProductRepository.java`:
  ```java
  @Modifying
  @Query("""
          UPDATE Product p
          SET p.quantity = p.quantity - :qty,
              p.sold = p.sold + :qty
          WHERE p.id = :productId
            AND p.quantity >= :qty
          """)
  int decreaseStock(@Param("productId") Long productId, @Param("qty") int qty);
  ```
- **Bước 2**: Trong `OrderService.placeOrder` (đang bọc `@Transactional`), sắp xếp danh sách món theo `productId` tăng dần để tránh Deadlock rồi gọi `decreaseStock`:
  ```java
  List<CartDetail> sortedCartDetails = new ArrayList<>(cartDetails);
  sortedCartDetails.sort(Comparator.comparing(cd -> cd.getProduct().getId()));
  for (CartDetail cd : sortedCartDetails) {
      int updated = productRepository.decreaseStock(cd.getProduct().getId(), cd.getQuantity());
      if (updated == 0) {
          throw new CommonException(ErrorCode.PRODUCT_OUT_OF_STOCK,
                  "Product " + cd.getProduct().getId() + " does not have enough stock");
      }
  }
  ```
- **Bước 3**: Xóa dòng `product.setQuantity(...)` trong `CartService.addProductsToCart` (chỉ kiểm tra đủ hàng khi thêm vào giỏ, chỉ trừ thật 1 lần duy nhất lúc đặt hàng).

#### C. Vì sao cách này chạy đúng?
- MySQL InnoDB khóa đúng **1 dòng `product_id`** trong lúc chạy `UPDATE`. Khách A trừ từ `1 → 0` (`updated = 1`); Khách B chạy ngay sau thấy `quantity = 0 < 1` nên không sửa dòng nào (`updated = 0`) → ném `PRODUCT_OUT_OF_STOCK` và `@Transactional` tự rollback toàn bộ đơn của Khách B.
- Hai khách mua 2 món khác nhau vẫn chạy song song bình thường, không chặn nhau.

---

### Vấn đề 2: Tranh chấp lượt dùng Voucher (`Voucher.usageLimit`)

#### A. Nguyên nhân
- Code cũ kiểm tra `voucher.getUsageLimit() == 0` rồi mới `voucher.setUsageLimit(voucher.getUsageLimit() - 1)` trong Java.
- Nếu voucher còn `usageLimit = 1` và 2 khách cùng áp mã: cả 2 đều qua bước kiểm tra → vượt giới hạn lượt dùng.
- Ngoài ra, nếu vì lý do nào đó `usageLimit` bị âm (`-1`), điều kiện `== 0` không bắt được sẽ cho phép dùng mãi mãi.

#### B. Cách fix đã áp dụng
- Thêm **Atomic Conditional UPDATE** trong `VoucherRepository.java`:
  ```java
  @Modifying
  @Query("""
          UPDATE Voucher v
          SET v.usageLimit = v.usageLimit - 1
          WHERE v.id = :voucherId
            AND v.usageLimit > 0
          """)
  int decrementUsageLimit(@Param("voucherId") Long voucherId);
  ```
- Trong `VoucherService.java`:
  - Sửa `checkUsageVoucher` từ `== 0` thành `<= 0`.
  - Thêm `consumeVoucherUsage(voucher)` gọi `decrementUsageLimit`; nếu `updated == 0` thì ném `ErrorCode.VOUCHER_FULLY_USED`.
- Trong `OrderService.placeOrder`: thay `voucher.setUsageLimit(...)` bằng `voucherService.consumeVoucherUsage(voucher)`.

---

### Vấn đề 3: Double-submit Đặt hàng từ cùng 1 giỏ (`placeOrder`)

#### A. Nguyên nhân
- Khách bấm nút "Đặt hàng" 2 lần cực nhanh (hoặc trình duyệt/mạng tự retry):
  ```text
  Request 1: SELECT cart_details --> thấy [Món A, Món B]
  Request 2: SELECT cart_details --> cũng thấy [Món A, Món B] (vì Request 1 chưa kịp delete & commit)
  Request 1: Tạo Đơn #101, xóa cart_details, gửi email
  Request 2: Tạo Đơn #102, xóa cart_details, gửi email  --> Trùng đơn hàng!
  ```

#### B. Cách fix đã áp dụng (2 lớp bảo vệ kết hợp)

**Lớp 1 — Khóa dòng `CartDetail` (`PESSIMISTIC_WRITE`)**:
- Trong `CartDetailRepository.java`:
  ```java
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT cd FROM CartDetail cd JOIN FETCH cd.product WHERE cd.id IN :ids ORDER BY cd.id ASC")
  List<CartDetail> findByIdInForUpdate(@Param("ids") List<Long> ids);
  ```
- Request 1 khóa các dòng `CartDetail`, tạo đơn, xóa chúng và commit. Request 2 chờ ở `SELECT ... FOR UPDATE`, khi vào được thì các dòng đó đã bị xóa → trả về rỗng → ném `NO_AVAILABLE_ITEMS`, không tạo đơn thứ 2 (bảo vệ ngay cả khi client không gửi `idempotencyKey`).

**Lớp 2 — Idempotency Key (`orders.idempotency_key` UNIQUE)**:
- **Backend**:
  - Thêm cột `idempotency_key` (`unique = true`) trong `Order.java` và `findByIdempotencyKey` trong `OrderRepository.java`.
  - Thêm trường `idempotencyKey` trong `CheckoutRequestDTO.java` và `CreateOrderData.java`.
  - Đầu hàm `OrderService.placeOrder`: nếu `idempotencyKey` đã có đơn của đúng user đó → trả về ngay `OrderResponseDTO` của đơn cũ (không trừ kho, không tạo đơn mới, không bắn lại `OrderCreatedEvent`).
- **Frontend**:
  - `CheckoutPage.jsx` sinh sẵn 1 UUID bằng `useRef(crypto.randomUUID())` cho mỗi phiên checkout và gửi kèm trong `callPlaceAnOrder` (`api.js`).

---

### Vấn đề 4: PayOS Webhook gửi trùng song song (`handlePayment`)

#### A. Nguyên nhân
- Các cổng thanh toán (như PayOS) thường tự retry webhook nếu mạng chậm.
- Dù `OrderService.handlePayment` đã có `if (isPayment(order)) return;`, nhưng lệnh đọc trước đó là `findByOrderCode` (SELECT thường, không khóa dòng):
  ```text
  Webhook 1: SELECT order --> thấy paymentStatus = PENDING
  Webhook 2: SELECT order --> cũng thấy paymentStatus = PENDING
  Webhook 1: cập nhật PAID, bắn OrderPaidEvent (gửi email lần 1)
  Webhook 2: cập nhật PAID, bắn OrderPaidEvent (gửi email lần 2!)
  ```

#### B. Cách fix đã áp dụng
- Thêm `findByOrderCodeForUpdate` gắn `@Lock(LockModeType.PESSIMISTIC_WRITE)` trong `OrderRepository.java`:
  ```java
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT o FROM Order o WHERE o.orderCode = :orderCode")
  Optional<Order> findByOrderCodeForUpdate(@Param("orderCode") Long orderCode);
  ```
- Trong `OrderService.handlePayment`: đổi sang gọi `findByOrderCodeForUpdate(orderCode)`.
- **Kết quả**: Webhook 2 bị giữ chờ cho đến khi Webhook 1 commit xong. Khi Webhook 2 vào, nó đọc thấy `paymentStatus == PAID` → đi vào nhánh `if (isPayment(order)) return;` và kết thúc êm đẹp, không bắn trùng event.

---

## Phần 3: Bảng tóm tắt — Khi nào dùng kỹ thuật nào?

| Bài toán | Kỹ thuật áp dụng | Lý do chọn |
| :--- | :--- | :--- |
| Trừ tồn kho (`quantity`, `sold`) & lượt voucher (`usageLimit`) | **Atomic Conditional UPDATE** (`UPDATE ... WHERE ...`) | Nhanh nhất, khóa cực ngắn đúng 1 dòng, vừa check vừa trừ trong 1 lệnh SQL. |
| Đặt nhiều món trong cùng 1 đơn | **Lock Ordering (`sort` theo `productId`)** | Triệt tiêu nguy cơ Deadlock khi 2 đơn mua chéo cùng tập món. |
| Chống 2 request xử lý cùng 1 giỏ / cùng 1 webhook | **Pessimistic Write Lock** (`SELECT ... FOR UPDATE`) | Tuần tự hóa chính xác 2 request cùng đụng 1 bản ghi trong thời gian transaction chạy. |
| Chống retry mạng / bấm đúp nút Đặt hàng | **Idempotency Key** (`UNIQUE` column + UUID từ FE) | Đảm bảo gửi lại cùng 1 yêu cầu nhiều lần chỉ tạo đúng 1 đơn hàng duy nhất. |

---

## Phần 4: Danh sách file đã sửa & Unit Test kiểm chứng

### Files đã cập nhật
- Backend:
  - `feature/product/repository/ProductRepository.java` (`decreaseStock`)
  - `feature/voucher/repository/VoucherRepository.java` (`decrementUsageLimit`)
  - `feature/voucher/service/VoucherService.java` (`checkUsageVoucher`, `consumeVoucherUsage`)
  - `feature/cart/repository/CartDetailRepository.java` (`findByIdInForUpdate`)
  - `feature/cart/service/CartService.java` (bỏ trừ tồn kho trùng)
  - `feature/order/domain/Order.java` (`idempotencyKey`)
  - `feature/order/dto/CheckoutRequestDTO.java`, `CreateOrderData.java`
  - `feature/order/repository/OrderRepository.java` (`findByIdempotencyKey`, `findByOrderCodeForUpdate`)
  - `feature/order/service/OrderService.java` (`placeOrder`, `handlePayment`)
- Frontend:
  - `src/services/api.js` (`callPlaceAnOrder`)
  - `src/pages/checkout/CheckoutPage.jsx` (`idempotencyKeyRef`)

### Unit Test đã bổ sung & vượt qua
- `OrderServiceTest`:
  - `placeOrderSuccessfully` (xác minh gọi `decreaseStock` & `findByIdInForUpdate`)
  - `placeOrder_whenOutOfStock_shouldThrowAndNotCreateOrder`
  - `placeOrder_multipleItems_decreasesStockInAscendingProductIdOrder` (xác minh thứ tự `InOrder` chống deadlock)
  - `placeOrder_whenDuplicateIdempotencyKey_returnsExistingOrderWithoutReservingStock`
  - `handlePaymentSuccessfully` & `handlePayment_whenAlreadyPaid_returnsIdempotentlyWithoutPublishingEvent`
- `VoucherServiceTest`:
  - `consumeVoucherUsage_Success` & `consumeVoucherUsage_Exhausted_ThrowsException`
