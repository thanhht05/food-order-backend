# Phân tích các vấn đề Race Condition trong dự án Food Order

Hiện tại toàn bộ backend (`food-order-backend`) **chưa áp dụng cơ chế khóa đồng thời** (`@Lock` / `FOR UPDATE`, `@Version` Optimistic Lock, hay Atomic Conditional `UPDATE ... WHERE`), dẫn đến **5 điểm race condition chính** trong luồng đặt hàng, voucher, giỏ hàng và thanh toán.

---

## 1. Tranh chấp tồn kho (`Product.quantity`) và số lượng đã bán (`Product.sold`)
- **Mức độ**: Rất cao
- **Vị trí code**:
  - `OrderService.java` (`createOrderDetal`, dòng 361–364): `p.setQuantity(p.getQuantity() - cd.getQuantity())`
  - `OrderService.java` (`updateSoldQuantity`, dòng 256–258): `cd.getProduct().setSold(cd.getProduct().getSold() + 1)`
  - `CartService.java` (`addProductsToCart`, dòng 61–88): đọc `product.getQuantity()` → kiểm tra đủ hàng → trừ `quantity`.
- **Kịch bản lỗi (Read-Modify-Write / Lost Update)**:
  - Món ăn chỉ còn `quantity = 1`.
  - Hai khách hàng đặt mua cùng lúc → cả 2 thread đều đọc `quantity = 1` → cả 2 đều vượt qua kiểm tra và cùng trừ → **bán vượt tồn kho (overselling)** và sai lệch số liệu `sold`.
- **Lỗi logic đi kèm**:
  - `Product.quantity` đang bị trừ **2 lần**: 1 lần khi thêm vào giỏ (`CartService.addProductsToCart`) và 1 lần nữa khi tạo đơn (`OrderService.createOrderDetal`).

---

## 2. Tranh chấp Voucher (`Voucher.usageLimit` và 1 user dùng trùng mã)
- **Mức độ**: Rất cao
- **Vị trí code**:
  - `OrderService.java` (`placeOrder`, dòng 276–285)
  - `VoucherService.java` (`checkUsageVoucher` & `checkVoucherBeforeApply`, dòng 172–194)
- **Kịch bản lỗi**:
  1. **Vượt giới hạn lượt dùng**: Voucher chỉ còn `usageLimit = 1`, 2 khách đặt cùng lúc → cả 2 đều thấy `usageLimit != 0` → cả 2 đều được giảm giá. Nếu `usageLimit` bị trừ xuống `-1`, điều kiện `voucher.getUsageLimit() == 0` (thay vì `<= 0`) sẽ **cho phép dùng vô hạn về sau**.
  2. **1 user lách dùng 1 mã nhiều lần**: 1 user gửi 2 request `placeOrder` song song → cả 2 đều đọc `existsByUserAndVoucher == false` → tạo 2 đơn cùng áp dụng 1 voucher.

---

## 3. Double-submit Đặt hàng từ cùng 1 giỏ (`placeOrder`)
- **Mức độ**: Cao
- **Vị trí code**:
  - `OrderService.java` (`placeOrder`, dòng 261–329)
- **Kịch bản lỗi**:
  - Khách bấm nút "Đặt hàng" 2 lần liên tiếp (hoặc client tự retry khi mạng chậm) → 2 request song song cùng gọi `cartDetailRepository.findByIdIn(...)` trước khi request 1 kịp `deleteAll(cartDetails)` và commit → tạo ra **2 đơn hàng trùng lặp** từ cùng 1 giỏ và phát 2 sự kiện `OrderCreatedEvent` (gửi trùng email).

---

## 4. PayOS Webhook gửi trùng song song (`handlePayment`)
- **Mức độ**: Trung bình – Cao
- **Vị trí code**:
  - `OrderService.java` (`handlePayment`, dòng 118–160)
- **Kịch bản lỗi**:
  - Dù đã có kiểm tra `if (isPayment(order)) return;`, nhưng đây là kiểm tra trên dữ liệu vừa `SELECT` thường (không khóa dòng).
  - Nếu PayOS gửi 2 webhook song song khi retry, cả 2 thread đều thấy `paymentStatus = PENDING` → cả 2 đều cập nhật `PAID` và **publish 2 lần `OrderPaidEvent`** (gửi trùng email xác nhận thanh toán / xử lý lặp).

---

## 5. Thêm sản phẩm trùng vào giỏ hàng (`addProductsToCart`)
- **Mức độ**: Trung bình
- **Vị trí code**:
  - `CartService.java` (`addProductsToCart`, dòng 54–90)
- **Kịch bản lỗi**:
  - User bấm "Thêm vào giỏ" 2 lần cực nhanh khi sản phẩm chưa có trong giỏ → cả 2 request đều thấy `existingItem.isEmpty()` → chèn **2 dòng `CartDetail` trùng nhau** cho cùng 1 sản phẩm (hoặc 2 `Cart` nếu chưa có unique constraint).

---

## Hướng xử lý đề xuất (theo thứ tự ưu tiên)

### 1. Tồn kho & Voucher: Dùng Atomic Conditional UPDATE ở MySQL
Nhanh, không cần giữ lock dài, tránh deadlock:

```sql
-- Trừ tồn kho & tăng sold nguyên tử (chỉ thành công khi đủ hàng)
UPDATE products
SET quantity = quantity - :qty,
    sold = sold + :qty
WHERE id = :productId
  AND quantity >= :qty;
```
*(Nếu số dòng bị ảnh hưởng `== 0` → ném `ErrorCode.PRODUCT_OUT_OF_STOCK`.)*

```sql
-- Trừ lượt sử dụng voucher nguyên tử
UPDATE vouchers
SET usage_limit = usage_limit - 1
WHERE id = :voucherId
  AND usage_limit > 0;
```
*(Nếu số dòng bị ảnh hưởng `== 0` → ném `ErrorCode.VOUCHER_FULLY_USED`, đồng thời sửa `checkUsageVoucher` thành `usageLimit <= 0`.)*

### 2. PayOS Webhook (`handlePayment`): Khóa dòng hoặc Conditional UPDATE
- **Cách A**: Gắn `@Lock(LockModeType.PESSIMISTIC_WRITE)` (`SELECT ... FOR UPDATE`) trên `findByOrderCode` để tuần tự hóa các webhook trùng của cùng 1 đơn.
- **Cách B**: Dùng `UPDATE orders SET payment_status = 'PAID', order_status = 'CONFIRMED' WHERE order_code = :code AND payment_status <> 'PAID'` và **chỉ publish `OrderPaidEvent` khi affected rows `== 1`**.

### 3. Chống Double-submit, Dùng trùng Voucher & Trùng CartDetail bằng DB Constraint
- **Chống double-submit `placeOrder`**: Truyền `idempotencyKey` (UUID sinh từ Frontend cho mỗi phiên checkout) và đặt `UNIQUE` trên cột `orders.idempotency_key`.
- **Chống 1 user dùng 1 voucher nhiều lần**: Tạo bảng `voucher_usages(user_id, voucher_id)` với `UNIQUE(user_id, voucher_id)` (hoặc đặt unique constraint tương ứng).
- **Chống trùng món trong giỏ**: Đặt `UNIQUE(cart_id, product_id)` trên bảng `cart_details` và `UNIQUE(user_id)` trên bảng `carts`.
