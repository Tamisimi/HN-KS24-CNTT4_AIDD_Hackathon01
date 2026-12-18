# Implementation Plan — LaundryGo Orders

## Step 1: Environment & Initial Git Commit
- Verify Java 17, MySQL 8, Node.js, and `.env` (`DB_PASSWORD`, `LAUNDRYGO_TODAY=2026-12-22`).
- Initialize Git repository at `starter-kit/`, verify `.env` is ignored, and create the first untouched starter-kit commit.
- **Verify:** `git log --oneline` shows 1 commit; `git status` is clean.

## Step 2: Preparation Documents & Diff Review
- Create `docs/conventions.md`, `docs/spec.md`, and `docs/plan.md`.
- Analyze `sample-agent.diff` for the 3 business logic bugs and record them in `submission.md` Section 5.
- **Verify:** All 3 preparation documents exist and cover edge cases, out-of-scope items, and the self-decided partial-loss rule.

## Step 3: Baseline Database & App Verification
- Load `laundrygo-orders/database/init.sql` into MySQL.
- Start Spring Boot backend via `gradlew.bat bootRun` and React frontend via `npm run dev`.
- **Verify:** `GET /api/health` returns `today: 2026-12-22` and `GET /api/orders` returns 22 orders.

## Step 4: Section 4.1 (Filter Fixes, Service Filter, Mark Ready)
- Backend: Fix `status`/`washDate` invalid filter handling to return `400`, add `serviceType` filter, add `POST /api/orders/{id}/ready`.
- Frontend: Add `serviceType` dropdown filter and "Giặt xong" button per row.
- **Verify:** Test valid/invalid filters (`400`), `ready` on valid order (#3), `ready` before wash date (#2 -> `409`), `ready` on non-existent order (`404`), and UI interaction. Commit progress.

## Step 5: Section 4.2 (Reschedule & History)
- MySQL/JPA: Add `RescheduleLog` entity (`reschedule_logs` table) and repository.
- Backend: Add `POST /api/orders/{id}/reschedule` and `GET /api/orders/{id}/reschedules` with all validations, capacity check, fee calculation, and history logging.
- Frontend: Add "Dời lịch" modal/inline form and persistent "Lịch sử dời lịch" viewer per order.
- **Verify:** Test 1-day & 3-day reschedule fees, capacity overflow (`409`), 3rd reschedule (`409`), `washDate <= TODAY` (`409`), `CANCELLED` (`409`), invalid date (`400`), and reload persistence. Commit progress.

## Step 6: Section 4.3 (Pickup, Loyalty Points, Partial Loss & Customer Report)
- MySQL/JPA: Add `payment_method`, `partial_loss`, `lost_weight_kg`, `compensation_fee` to `LaundryOrder`.
- Backend: Add `POST /api/orders/{id}/pickup` (normal + partial loss) and `GET /api/reports/customers`.
- Frontend: Add "Lấy đồ" modal/form (payment method + optional partial loss) and Customer Report section (`from` / `to` date inputs + table).
- **Verify:** Test on-time pickup (points added), late pickup (fee capped at `washFee`, 0 points), invalid payment (`400`), wrong status (`409`), partial loss test case, and report `2026-12-10`..`2026-12-21` (4 rows matching spec). Commit progress.

## Step 7: Final Clean Verification & Submission
- Reset DB with `init.sql` (stop backend, run `init.sql`, restart backend) and verify end-to-end flows + `npm run build` (no errors).
- Record real test evidence, `git log --oneline`, `git diff --stat`, `git status` in `submission.md`.
- Final commit and verify `git status` is clean and `.env`/build artifacts are untracked.
