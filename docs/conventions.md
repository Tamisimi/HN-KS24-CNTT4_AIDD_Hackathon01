# Project Conventions — LaundryGo Orders

## 1. Tech Stack & Runtime
- **Backend:** Java 17 (Gradle toolchain `17`), Spring Boot 3.3.5, Spring Data JPA, MySQL 8.0 (`laundrygo_db`), port `8080`.
- **Frontend:** React 18 + Vite, port `5173` (proxy `/api` -> `http://localhost:8080`).
- **System Date:** Always read `TODAY` from `laundrygo.today` (`LAUNDRYGO_TODAY=2026-12-22` in `.env`) via `OrderService.getToday()`. Never use `LocalDate.now()` in business logic.

## 2. Naming & Code Quality
- All new files, classes, methods, variables, database tables, and columns must use meaningful English names (e.g., `reschedule_logs`, `payment_method`, `RescheduleLog`, `PickupOrderRequest`).
- Keep controllers thin: HTTP mapping and request parameter binding only. All validation, business rules, and transactions belong in `OrderService`.
- Do not hardcode sample IDs, dates, prices, capacities, or customer points from `init.sql` in production code. All calculations must derive from database entities and domain constants.
- Preserve existing API contracts (`GET /api/service-types`, `GET /api/customers`, `GET /api/orders`, `POST /api/orders`) and existing UI flows.

## 3. Error Handling & HTTP Status Codes
- Use `ApiException(HttpStatus, message)` handled by `GlobalExceptionHandler` so all errors return JSON `{ "error": "..." }`.
- **400 Bad Request:** Missing/invalid input format, invalid enum value, invalid calendar date (e.g., `2026-13-01`), `from > to`, invalid `paymentMethod`, invalid `newWashDate` range.
- **404 Not Found:** Order, customer, or service type ID does not exist.
- **409 Conflict:** Business state/rule violation (wrong order status, wash date not yet reached for `READY`, wash date is today or past for `RESCHEDULE`, max reschedule limit reached, daily machine capacity exceeded).

## 4. Database & Schema Rules
- MySQL columns use `snake_case`; JPA entities map explicitly with `@Column(name = ...)`.
- `init.sql` drops and recreates `laundrygo_db`. Any new table or column required by the application must be compatible with `spring.jpa.hibernate.ddl-auto=update` (or documented migration) so restarting Backend after running `init.sql` works seamlessly.
- All monetary values (VND) and loyalty points are integers (`int` / `INT`).

## 5. Git & Repository Hygiene
- Do not modify `sample-agent.diff`.
- Never commit `.env`, `backend/build/`, `backend/.gradle/`, `frontend/node_modules/`, or `frontend/dist/`.
- Commit incrementally by milestone after verifying both backend and frontend.
