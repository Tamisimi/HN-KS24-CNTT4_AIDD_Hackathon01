# PHIẾU NỘP BÀI – HACKATHON 01

- **Mã đề:** 12
- **Họ và tên:** Phạm Quốc lộc
- **Lớp:** HN-KS24-CNTT4
- **Link repository GitHub:** https://github.com/Tamisimi/HN-KS24-CNTT4_AIDD_Hackathon01
- **Hệ điều hành:** Windows
- **Phiên bản Java, Node.js:** JDK 21 (target bytecode Java 17), Node.js v26.13.0

---

## 1. Tài liệu chuẩn bị trước khi giao việc cho agent (mục 4.5)

Ghi đường dẫn các tệp quy ước dự án, đặc tả và kế hoạch trong repository (giảng viên chấm trực tiếp trên các tệp này). Ghi rõ tệp và mục chứa quyết định của bạn về trường hợp đồ giặt bị thất lạc một phần (mục 4.3):

```text
- Quy ước dự án: docs/conventions.md
- Đặc tả nghiệp vụ & trường hợp biên & phạm vi không làm: docs/spec.md
- Kế hoạch triển khai theo từng bước: docs/plan.md
- Quy tắc tự quyết (đồ giặt bị thất lạc một phần): docs/spec.md — Mục "4.3. Self-Decided Business Rule: Partial Laundry Loss on Pickup"
```

---

## 2. Bằng chứng chạy thật – mục 4.1 (Lọc đơn, lọc theo dịch vụ, giặt xong)

Ghi đầu vào và kết quả chạy thật: ca thành công và ca lỗi (VD: trạng thái sai, ngày giặt sai, lọc dịch vụ kết hợp trạng thái, dịch vụ sai, giặt xong đơn chưa tới ngày giặt, giặt xong đơn không tồn tại).

```shell
GET /api/orders?status=DONE
GET /api/orders?washDate=2026-13-01
GET /api/orders?serviceType=IRON_ONLY
GET /api/orders?status=RECEIVED&serviceType=DRY_CLEAN
POST /api/orders/3/ready
POST /api/orders/2/ready
POST /api/orders/3/ready
POST /api/orders/999/ready
```

```text
GET /api/orders?status=DONE -> 400 {"error":"Invalid status filter"}
GET /api/orders?washDate=2026-13-01 -> 400 {"error":"washDate is not a valid calendar date"}
GET /api/orders?serviceType=IRON_ONLY -> 400 {"error":"Invalid serviceType filter"}
GET /api/orders?status=RECEIVED&serviceType=DRY_CLEAN -> 200 (trả về 3 đơn: #2, #6, #11)
POST /api/orders/3/ready -> 200 {"order":{"id":3,...,"washDate":"2026-12-21","status":"READY","pickupDeadline":"2026-12-24",...}}
POST /api/orders/2/ready -> 409 {"error":"Order cannot be marked ready before its wash date"}
POST /api/orders/3/ready -> 409 {"error":"Only RECEIVED orders can be marked ready"}
POST /api/orders/999/ready -> 404 {"error":"Order not found"}
```

---

## 3. Bằng chứng chạy thật – mục 4.2 (Dời lịch và lịch sử)

Ghi các ca: dời 1–2 ngày, dời từ 3 ngày, ngày mới vượt sức chứa, dời lần 3, ngày mới sai, đơn có ngày giặt là hôm nay, đơn đã huỷ, xem lịch sử.

```shell
POST /api/orders/2/reschedule {"newWashDate":"2026-12-25"}
POST /api/orders/5/reschedule {"newWashDate":"2026-12-28"}
POST /api/orders/16/reschedule {"newWashDate":"2026-12-27"}
POST /api/orders/6/reschedule {"newWashDate":"2026-12-28"}
POST /api/orders/4/reschedule {"newWashDate":"2026-13-01"}
POST /api/orders/4/reschedule {"newWashDate":"2026-12-23"}
POST /api/orders/4/reschedule {"newWashDate":"2026-12-29"}
POST /api/orders/1/reschedule {"newWashDate":"2026-12-23"}
POST /api/orders/10/reschedule {"newWashDate":"2026-12-26"}
GET /api/orders/5/reschedules
```

```text
POST /api/orders/2/reschedule -> 200 (fee: 6000, washDate: "2026-12-25", rescheduleCount: 1, rescheduleFee: 6000)
POST /api/orders/5/reschedule -> 200 (fee: 24000, washDate: "2026-12-28", rescheduleCount: 1, rescheduleFee: 24000)
POST /api/orders/16/reschedule -> 409 {"error":"Daily machine capacity of this service is full on the new day"}
POST /api/orders/6/reschedule -> 409 {"error":"Maximum reschedule limit (2) reached"}
POST /api/orders/4/reschedule (2026-13-01) -> 400 {"error":"newWashDate is not a valid calendar date"}
POST /api/orders/4/reschedule (2026-12-23) -> 400 {"error":"newWashDate must be after the current washDate"}
POST /api/orders/4/reschedule (2026-12-29) -> 400 {"error":"One reschedule moves the wash date by at most 5 days"}
POST /api/orders/1/reschedule -> 409 {"error":"The wash date is today or has passed; it cannot be moved"}
POST /api/orders/10/reschedule -> 409 {"error":"Only RECEIVED orders can be rescheduled"}
GET /api/orders/5/reschedules -> 200 (history có 1 dòng: oldWashDate="2026-12-25", newWashDate="2026-12-28", movedDays=3, fee=24000, rescheduledAt="2026-12-22")
```

---

## 4. Bằng chứng chạy thật – mục 4.3 (Lấy đồ và báo cáo)

Ghi các ca: lấy đúng hạn có điểm thưởng, lấy trễ 1–2 ngày, lấy trễ từ 3 ngày, phí lưu kho chạm trần, lấy đơn chưa giặt xong, đồ thất lạc một phần (theo quyết định của bạn), báo cáo một khoảng ngày, báo cáo sai tham số.

```shell
GET /api/reports/customers?from=2026-12-10&to=2026-12-21
GET /api/reports/customers?from=2026-12-10
GET /api/reports/customers?from=2026-12-22&to=2026-12-10
GET /api/reports/customers?from=2026-13-01&to=2026-12-21
POST /api/orders/12/pickup {"paymentMethod":"CARD"}
POST /api/orders/13/pickup {"paymentMethod":"CASH"}
POST /api/orders/14/pickup {"paymentMethod":"CASH"}
POST /api/orders/15/pickup {"paymentMethod":"CARD"}
POST /api/orders/12/ready {}
POST /api/orders/12/reschedule {"newWashDate":"2026-12-25"}
POST /api/orders/1/pickup {"paymentMethod":"CASH"}
POST /api/orders/3/ready {}
POST /api/orders/3/pickup {"paymentMethod":"BANK"}
POST /api/orders/3/pickup {"paymentMethod":"CASH","partialLoss":true,"lostWeightKg":2}
POST /api/orders/999/pickup {"paymentMethod":"CASH"}
```

```text
GET /api/reports/customers?from=2026-12-10&to=2026-12-21 -> 200 (4 dòng: KH 1: 1 đơn, 0 trễ, 150000; KH 2: 1 đơn, 1 trễ, 81000; KH 5: 2 đơn, 0 trễ, 270000; KH 6: 1 đơn, 1 trễ, 213000)
GET /api/reports/customers?from=2026-12-10 -> 400 {"error":"to must be a valid YYYY-MM-DD date"}
GET /api/reports/customers?from=2026-12-22&to=2026-12-10 -> 400 {"error":"from date cannot be after to date"}
GET /api/reports/customers?from=2026-13-01&to=2026-12-21 -> 400 {"error":"from is not a valid calendar date"}
POST /api/orders/12/pickup (CARD) -> 200 (đúng hạn: storageFee=0, pointsEarned=14, customer.points=74, status="PICKED_UP")
POST /api/orders/13/pickup (CASH) -> 200 (trễ 2 ngày: storageFee=15000, pointsEarned=0)
POST /api/orders/14/pickup (CASH) -> 200 (trễ 4 ngày: storageFee=33000, pointsEarned=0)
POST /api/orders/15/pickup (CARD) -> 200 (trễ 7 ngày, washFee=40000: storageFee=40000 chạm trần, pointsEarned=0)
POST /api/orders/12/ready -> 409 {"error":"Only RECEIVED orders can be marked ready"}
POST /api/orders/12/reschedule -> 409 {"error":"Only RECEIVED orders can be rescheduled"}
POST /api/orders/1/pickup -> 409 {"error":"Only READY orders can be picked up"}
POST /api/orders/3/pickup (BANK) -> 400 {"error":"paymentMethod must be CASH or CARD"}
POST /api/orders/3/pickup (partialLoss=true, lostWeightKg=2) -> 200 (washFee=80000, compensationFee=40000, storageFee=0, pointsEarned=0, status="PICKED_UP")
POST /api/orders/999/pickup -> 404 {"error":"Order not found"}
```

---

## 5. Phản biện mã agent – mục 4.4 (`sample-agent.diff`)

| STT | Đoạn mã lỗi | Hậu quả khi chạy thật (ví dụ bằng dữ liệu mẫu) | Cách sửa đúng |
|---|---|---|---|
| 1 | `OrderService.markReady` (dòng 260–263 của `sample-agent.diff`): `long daysUntilWash = ChronoUnit.DAYS.between(order.getWashDate(), today); if (daysUntilWash > 0) { throw new ApiException(HttpStatus.CONFLICT, ...); }` | Tính ngược dấu `today - washDate`. Với đơn đã qua ngày giặt như đơn #3 (`washDate = 2026-12-21`, `today = 2026-12-22`), `daysUntilWash = 1 > 0` nên bị chặn `409` sai; ngược lại đơn chưa tới ngày giặt như đơn #2 (`washDate = 2026-12-24`) có `daysUntilWash = -2 <= 0` lại được đánh dấu `READY` sai quy tắc. | Kiểm tra `if (order.getWashDate().isAfter(today))` thì ném `ApiException(HttpStatus.CONFLICT, "Order cannot be marked ready before its wash date")`. |
| 2 | `OrderService.rescheduleOrder` (dòng 270–290 của `sample-agent.diff`): Không kiểm tra trạng thái đơn `order.getStatus() != OrderStatus.RECEIVED`. | Cho phép dời lịch các đơn không ở trạng thái `RECEIVED` nếu thoả điều kiện ngày. Ví dụ đơn #10 trong `init.sql` đang ở trạng thái `CANCELLED` (`washDate = 2026-12-25`), khi gọi dời sang `2026-12-26` hệ thống không trả `409` mà cho dời lịch thành công và tính phí. | Kiểm tra `if (order.getStatus() != OrderStatus.RECEIVED)` ngay sau `findOrder(orderId)` và ném `ApiException(HttpStatus.CONFLICT, "Only RECEIVED orders can be rescheduled")`. |
| 3 | `OrderService.rescheduleOrder` (dòng 292–295 của `sample-agent.diff`): `int fee = LOW_DAILY_HOLDING_FEE * movedDays; if (movedDays > LOW_FEE_DAYS) { fee += HIGH_DAILY_HOLDING_FEE * (movedDays - LOW_FEE_DAYS); }` | Tính trùng `6.000` cho tất cả `movedDays` ngày rồi cộng thêm `9.000 * (movedDays - 1)`. Với đơn #5 (`washDate = 2026-12-25`) dời 3 ngày sang `2026-12-28`, công thức đúng là `6.000 + 2 × 9.000 = 24.000`, nhưng mã lỗi tính thành `6.000 × 3 + 9.000 × 2 = 36.000` (thừa 12.000 VND). | Tính `int fee = LOW_DAILY_HOLDING_FEE + Math.max(0, movedDays - LOW_FEE_DAYS) * HIGH_DAILY_HOLDING_FEE;`. |

---

## 6. Git, phạm vi sửa và build (mục 4.5)

Dán kết quả `git log --oneline`, `git diff --stat <commit đầu> HEAD`, `git status` và `npm run build` (trong `frontend/`). Ghi 1–2 câu nhận xét: có tệp nào bị sửa ngoài phạm vi không.

```text
=== git log --oneline ===
822d485 feat(4.3): add order pickup, partial loss rule, loyalty points, and customer report
0cca4df feat(4.2): add order reschedule, fee calculation, and reschedule history
e9bc397 feat(4.1): fix filter validation, add serviceType filter and mark ready
b5d59a0 docs: add project conventions, spec, plan, and sample-agent.diff review
d952b38 chore: initial starter-kit (exam 12)

=== git diff --stat d952b38 HEAD ===
 docs/conventions.md                                |  28 +++
 docs/plan.md                                       |  38 ++++
 docs/spec.md                                       | 142 ++++++++++++
 laundrygo-orders/backend/build.gradle              |   5 +-
 .../com/laundrygo/controller/OrderController.java  |  30 ++-
 .../com/laundrygo/controller/ReportController.java |  27 +++
 .../java/com/laundrygo/dto/CustomerReportRow.java  |  23 ++
 .../java/com/laundrygo/dto/PickupOrderRequest.java |  16 ++
 .../com/laundrygo/dto/RescheduleOrderRequest.java  |  13 ++
 .../java/com/laundrygo/model/LaundryOrder.java     |  25 +++
 .../java/com/laundrygo/model/PaymentMethod.java    |   6 +
 .../java/com/laundrygo/model/RescheduleLog.java    |  51 +++++
 .../repository/RescheduleLogRepository.java        |   9 +
 .../java/com/laundrygo/service/OrderService.java   | 228 ++++++++++++++++++-
 laundrygo-orders/frontend/src/App.jsx              | 245 ++++++++++++++++++++-
 laundrygo-orders/frontend/src/api/ordersApi.js     |  26 ++-
 submission.md                                      |  88 ++++++--
 17 files changed, 969 insertions(+), 31 deletions(-)

=== git status ===
On branch main
nothing to commit, working tree clean

=== npm run build ===
vite v5.4.21 building for production...
✓ 32 modules transformed.
dist/index.html                   0.42 kB │ gzip:  0.29 kB
dist/assets/index-D5ARogeF.css    0.97 kB │ gzip:  0.47 kB
dist/assets/index-NutpeByh.js   152.95 kB │ gzip: 48.93 kB
✓ built in 345ms

Nhận xét phạm vi sửa: Không có tệp nào bị sửa ngoài phạm vi. Tệp `sample-agent.diff`, `init.sql`, `.env` được giữ nguyên; các tệp `.env`, `backend/build/`, `backend/.gradle/`, `frontend/node_modules/`, `frontend/dist/` không nằm trong Git.
```
