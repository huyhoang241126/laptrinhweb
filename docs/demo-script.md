# Kịch bản Trình diễn 10 Phút (Demo Script — B14.3)

## Chuẩn bị trước buổi bảo vệ (5 phút trước giờ)
1. Chạy sẵn hệ thống: `./scripts/up.sh 1` và kiểm tra `docker compose ps` toàn bộ `healthy`.
2. Mở sẵn 4 cửa sổ trình duyệt:
   - Tab 1: **Eureka Dashboard** — http://localhost:8761
   - Tab 2: **Khách hàng (chế độ di động F12)** — http://localhost:8080
   - Tab 3: **Thu ngân / Quản lý** — http://localhost:8080/login (`cashier@cafe.local` / `Demo@1234`, mở `/staff/inbox`)
   - Tab 4: **Bếp KDS** — http://localhost:8080/login (`barista@cafe.local` / `Demo@1234`, mở `/staff/kds`)
3. Dự phòng: mở sẵn thư mục [docs/evidence/](evidence/) chứa đầu ra thật nếu mạng hoặc Docker gặp sự cố lúc trình diễn.

---

## Lịch trình 10 phút

| Thời điểm | Nội dung | Thao tác / Lệnh trình diễn | Điểm nhấn cần chỉ cho hội đồng |
|---|---|---|---|
| **0:00 – 1:00** | Kiến trúc & 3 tầng | Mở [docs/architecture.md](architecture.md) và [docs/evidence.md](evidence.md) | 10 service Tầng 1, mỗi service 1 schema MySQL, chia 3 tầng chạy gọn trên máy 8 GB; ánh xạ 16 yêu cầu đề. |
| **1:00 – 2:00** | Hệ thống đang chạy | Xem tab Eureka `:8761`; chạy:<br>`docker compose ps`<br>`curl -s http://localhost:8900/api/system/features \| jq` | Thấy 2 bản `PRODUCT-SERVICE`, tất cả container `healthy`, không mở cổng 3306/6379/9092 ra host; cờ `features` phản ánh đúng Tầng 1 (`inventory: false`, `kds: true`). |
| **2:00 – 4:00** | Luồng khách + SSE | Mở link QR bàn (từ `/admin/store` hoặc tab Khách), chọn **Cà phê sữa** + Size L + Sữa yến mạch + Trân châu → Đặt đơn. | Tab Thu ngân (`/staff/inbox`) bật thông báo và hiện đơn mới tức thì qua **SSE** (`order.new`); giá tính phía server qua `/internal/products/resolve`. |
| **4:00 – 5:00** | Bếp KDS & Thanh toán | Thu ngân bấm **Xác nhận** → Tab Bếp (`/staff/kds`) bấm làm món / **Bump** → Thu ngân thu tiền (tiền mặt hoặc VietQR) và hoàn tất đơn. | Tab Khách cập nhật trạng thái thời gian thực (`CONFIRMED` → `PREPARING` → `READY` → `COMPLETED`), xem hoá đơn `HD-yyMMdd-NNNN` và mã QR chuẩn EMVCo. |
| **5:00 – 6:00** | Truy vết & Cô lập DB (#4, #10) | `TRACE="demo-$(date +%s)"`<br>`curl -s -H "X-Correlation-Id: $TRACE" http://localhost:8900/api/products?size=1 >/dev/null`<br>`docker compose logs --since 30s api-gateway \| grep "$TRACE"` | Log JSON 1 dòng chứa `correlationId` (`traceId`); chỉ thêm bằng chứng cô lập DB trong [tier1-checks.txt](evidence/tier1-checks.txt) (`report_app` bị chặn `UPDATE audit_log`). |
| **6:00 – 7:00** | Cân bằng tải (#7) | Chạy `./scripts/load-test.sh` (hoặc chiếu [s2-load-test.txt](evidence/s2-load-test.txt) nếu gấp giờ). | 100 request chia **50 / 50** giữa `product-1` và `product-2`; dừng 1 bản vẫn phục vụ bình thường; bật lại cân bằng **20 / 20**. |
| **7:00 – 8:00** | Chịu lỗi & Phục hồi (#13) | Chạy `./scripts/kill-test.sh` (hoặc chiếu [s3-kill-test.txt](evidence/s3-kill-test.txt)). | Dừng `payment-service` → nhận `503 SERVICE_UNAVAILABLE` chuẩn `ErrorResponse`, đơn không mất; bật lại → thanh toán thành công `HD-...`. |
| **8:00 – 9:00** | Bất đồng bộ & Báo cáo (#9) | Đăng nhập `admin@cafe.local` mở **Báo cáo doanh thu** (`/admin/reports`, xem KPI, biểu đồ ngày/giờ SVG, xuất CSV UTF-8 BOM) hoặc chạy `./scripts/s4-kafka-pause-resume.sh`. | Doanh thu tự cập nhật từ Kafka `order.events` + `payment.events`; mục lợi nhuận hiển thị rõ "Cần bật tầng 2"; đủ 10 topic + 10 `.DLT`. |
| **9:00 – 9:30** | Giới hạn tần suất (#11) | Chạy `./scripts/rate-limit-test.sh` (Phần A token bucket gateway kèm `X-Forwarded-For` ngẫu nhiên + Phần B khoá đăng nhập 5 lần). | Thấy `HTTP 429 RATE_LIMITED` + `Retry-After` ở cả tầng gateway lẫn khoá tài khoản, không bị qua mặt bởi header giả. |
| **9:30 – 10:00** | Kết luận & Hạn chế | Mở [docs/report.md](report.md) mục 9. | Nêu thẳng các phần mô phỏng (VietQR/ví/push), hạ tầng đơn node, và lộ trình mở rộng Tầng 2–3 (`inventory`, `marketing`, `hr`). |

