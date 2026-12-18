# Functional & Technical Specification — LaundryGo Orders (Exam 12)

## 1. Existing Baseline (Must Not Break)
- `GET /api/health` -> `{ "status": "ok", "today": "2026-12-22" }`
- `GET /api/service-types`, `GET /api/customers`
- `GET /api/orders` (sorted by `id` ascending, supports `status`, `washDate`)
- `POST /api/orders` (validates input, computes `washFee = weightKg * pricePerKg`, checks daily machine capacity excluding `CANCELLED`, creates order in `RECEIVED`).

---

## 2. Section 4.1 — Order Filtering Fixes, Service Filter & Mark Ready

### 2.1. Filter Orders (`GET /api/orders`)
- Query parameters (all optional): `status`, `serviceType`, `washDate`.
- **Validation & Edge Cases:**
  - `status` (when non-empty): must match `OrderStatus` (`RECEIVED`, `READY`, `PICKED_UP`, `CANCELLED`). Otherwise -> `400`.
  - `serviceType` (when non-empty): must match `ServiceCode` (`WASH_FOLD`, `DRY_CLEAN`, `BEDDING`). Otherwise -> `400`.
  - `washDate` (when non-empty): must match `YYYY-MM-DD` and be a valid calendar date (via `parseStrictDate`). Otherwise -> `400`.
  - All three filters can be combined together (`AND` logic). Result remains sorted by `id` ascending.
- **UI:** Add a `serviceType` dropdown filter next to `status` and `washDate`.

### 2.2. Mark Order Ready (`POST /api/orders/{id}/ready`)
- **Preconditions:**
  - Order must exist -> else `404`.
  - Order `status` must be `RECEIVED` -> else `409` (cannot mark `READY`, `PICKED_UP`, or `CANCELLED` orders).
  - Order `washDate <= TODAY` (`!washDate.isAfter(today)`) -> else `409` (cannot mark ready before its wash date).
- **Effects:**
  - `status` = `READY`.
  - `pickupDeadline` = `TODAY.plusDays(2)`.
  - Returns `{ "order": <updated order> }` with `200 OK`.
- **UI:** Add a "Giặt xong" action button per order row (visible/enabled for `RECEIVED` orders, showing error banner if backend returns `409`).

---

## 3. Section 4.2 — Order Rescheduling & History

### 3.1. Database Schema (`reschedule_logs`)
Table `reschedule_logs`:
- `id BIGINT AUTO_INCREMENT PRIMARY KEY`
- `order_id BIGINT NOT NULL` (FK -> `laundry_orders.id`)
- `old_wash_date DATE NOT NULL`
- `new_wash_date DATE NOT NULL`
- `moved_days INT NOT NULL`
- `fee INT NOT NULL`
- `rescheduled_at DATE NOT NULL`

### 3.2. Reschedule Order (`POST /api/orders/{id}/reschedule`)
Request body: `{ "newWashDate": "YYYY-MM-DD" }`
- **Validation & Edge Cases (strict order):**
  1. Order must exist -> else `404`.
  2. Order `status` must be `RECEIVED` -> else `409` (including `READY`, `PICKED_UP`, `CANCELLED`).
  3. `newWashDate` must be a valid `YYYY-MM-DD` calendar date -> else `400`.
  4. `newWashDate` must be strictly after current `order.washDate` -> else `400`.
  5. `movedDays = ChronoUnit.DAYS.between(oldWashDate, newWashDate)` must satisfy `1 <= movedDays <= 5` -> else `400`.
  6. Current `order.washDate` must be strictly after `TODAY` (`oldWashDate.isAfter(today)`) -> else `409` (cannot reschedule if `washDate <= TODAY`).
  7. `order.rescheduleCount < 2` -> else `409` (3rd reschedule rejected).
  8. Machine capacity on `newWashDate` for `order.serviceType`: `bookedKg(serviceType, newWashDate, order.id) + order.weightKg <= dailyCapacityKg` (`CANCELLED` excluded, current order excluded) -> else `409`.
- **Fee Formula:**
  - `fee = 6000 + Math.max(0, movedDays - 1) * 9000` (1 day = 6,000; 2 days = 15,000; 3 days = 24,000; 4 days = 33,000; 5 days = 42,000).
- **Effects (Transactional):**
  - `order.washDate = newWashDate`
  - `order.rescheduleCount += 1`
  - `order.rescheduleFee += fee`
  - Insert 1 row into `reschedule_logs` with `oldWashDate`, `newWashDate`, `movedDays`, `fee`, `rescheduledAt = TODAY`.
  - Return `{ "order": savedOrder, "fee": fee, "history": [...] }`.
- **History Retrieval (`GET /api/orders/{id}/reschedules`):**
  - Returns `{ "order": order, "history": [...] }` (or `404` if order not found) so UI can display persistent history even after page reload.
- **UI:**
  - Each `RECEIVED` order has a "Dời lịch" button/form to pick `newWashDate` and submit.
  - Each order has a way to view reschedule history ("Lịch sử dời lịch"), persisted across page reloads.

---

## 4. Section 4.3 — Order Pickup, Loyalty Points, Self-Decided Rule & Customer Report

### 4.1. Database Schema Updates (`laundry_orders`)
Add columns to `laundry_orders`:
- `payment_method VARCHAR(20) NULL` (`CASH` or `CARD`)
- `partial_loss BOOLEAN NOT NULL DEFAULT FALSE`
- `lost_weight_kg INT NOT NULL DEFAULT 0`
- `compensation_fee INT NOT NULL DEFAULT 0`

### 4.2. Pickup Order (`POST /api/orders/{id}/pickup`)
Request body: `{ "paymentMethod": "CASH" | "CARD", "partialLoss"?: boolean, "lostWeightKg"?: number }`
- **Validation & Edge Cases:**
  1. Order must exist -> else `404`.
  2. Order `status` must be `READY` -> else `409` (`RECEIVED`, `PICKED_UP`, `CANCELLED` -> `409`).
  3. `paymentMethod` is required and must be `CASH` or `CARD` -> else `400`.
  4. Normal pickup (`partialLoss` omitted or `false`):
     - `lateDays = Math.max(0, ChronoUnit.DAYS.between(order.pickupDeadline, today))`.
     - `rawStorageFee = (lateDays == 0) ? 0 : (6000 + (lateDays - 1) * 9000)`.
     - `storageFee = Math.min(rawStorageFee, order.washFee)` (capped at `washFee`).
     - `pointsEarned = (lateDays == 0) ? (order.washFee / 10000) : 0`.
     - Add `pointsEarned` to `customer.points`.
- **Effects (Transactional):**
  - Update `order.storageFee`, `order.pointsEarned`, `order.paymentMethod`, `order.status = PICKED_UP`, `order.pickedUpDate = TODAY`.
  - Update `customer.points` if `pointsEarned > 0`.
  - Return `{ "order": savedOrder }`.
- **Post-condition:** Once `PICKED_UP`, calling `/ready` or `/reschedule` or `/pickup` returns `409`.

### 4.3. Self-Decided Business Rule: Partial Laundry Loss on Pickup
- **Question (Câu hỏi):** When a customer arrives to pick up a `READY` order and the shop discovers a partial loss of laundry items (`partialLoss = true`), how should the system handle washing fee reduction/compensation, storage fee, and loyalty points?
- **Decision (Quyết định):**
  - Optional fields on `POST /api/orders/{id}/pickup`: `partialLoss` (boolean, default `false`) and `lostWeightKg` (integer). Normal pickup only requires `paymentMethod`.
  - When `partialLoss = true`:
    1. `lostWeightKg` is required and must be an integer with `1 <= lostWeightKg < order.weightKg` (otherwise `400`).
    2. **Washing fee reduction:** The customer does not pay for the lost portion; `washFee` is reduced to `(order.weightKg - lostWeightKg) * order.serviceType.pricePerKg`.
    3. **Compensation:** Record `compensationFee = lostWeightKg * order.serviceType.pricePerKg` (100% of the lost portion's washing value as reference compensation).
    4. **Storage fee:** Waived (`storageFee = 0`), regardless of late days, because the shop caused an operational loss.
    5. **Loyalty points:** `pointsEarned = 0` (no reward points are granted on an order with a loss incident).
- **Rationale (Lý do):** Fairly avoids charging the customer for lost items and waives late storage fees when the shop is at fault, while keeping `washFee + rescheduleFee + storageFee` consistent in customer revenue reports and preventing loyalty point inflation on incident orders.
- **Test Case (Ca kiểm):**
  - Order #12 (`WASH_FOLD`, `7 kg`, `washFee = 140000`, `pricePerKg = 20000`, `status = READY`, `pickupDeadline = 2026-12-22`).
  - `POST /api/orders/12/pickup` with `{ "paymentMethod": "CASH", "partialLoss": true, "lostWeightKg": 2 }` on `TODAY = 2026-12-22`:
    - `washFee` becomes `(7 - 2) * 20000 = 100000`
    - `compensationFee = 2 * 20000 = 40000`
    - `storageFee = 0`
    - `pointsEarned = 0`
    - `status = PICKED_UP`, `pickedUpDate = 2026-12-22`.

### 4.4. Customer Pickup Report (`GET /api/reports/customers?from=YYYY-MM-DD&to=YYYY-MM-DD`)
- **Validation:**
  - Both `from` and `to` are required and must be valid `YYYY-MM-DD` calendar dates -> else `400`.
  - `from` must not be after `to` (`!fromDate.isAfter(toDate)`) -> else `400`.
- **Calculation:**
  - Filter orders with `status == PICKED_UP` and `fromDate <= pickedUpDate <= toDate` (inclusive).
  - Group by customer; only include customers with at least 1 matching order.
  - For each customer row:
    - `customerId`, `customerName`
    - `pickedUpCount`: count of matching orders
    - `lateCount`: count of matching orders where `pickedUpDate.isAfter(pickupDeadline)`
    - `totalAmount`: sum of `(washFee + rescheduleFee + storageFee)` across matching orders.
  - Sort by `customerId` ascending (no ranking).
- **UI:** Report section with `from` and `to` date inputs, "Xem báo cáo" button, and customer report table.

---

## 5. Out of Scope (Phạm vi không làm)
- Authentication / login / role-based access control.
- Order cancellation endpoint or editing order weight/service type after creation.
- Creating/editing customers or service types via UI/API.
- Modifying `LAUNDRYGO_TODAY` or `sample-agent.diff`.
