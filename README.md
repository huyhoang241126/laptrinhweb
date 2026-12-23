# Mộc Coffee — Hệ thống Microservices Quán Cà Phê

Hệ thống web quản lý và đặt món quán cà phê **Mộc Coffee** theo kiến trúc microservices (Spring Boot 3.3.5, Java 21, Spring Cloud, MySQL 8.4, Redis 7.4, Kafka KRaft 3.8.1, React + Vite + TypeScript), xây dựng phục vụ đồ án cuối môn **Chuyên đề Lập trình Web 2**.

> **Phạm vi hiện tại**: Đã triển khai đầy đủ mã nguồn và unit test cho cả **3 tầng (13 microservices + `cafe-common` + `cafe-events` + Frontend React)**:
> - **Tầng 1 (`./scripts/up.sh 1`)**: 10 service cốt lõi + 2 bản `product-service` + Frontend — đã chạy thật và kiểm chứng trên Docker Compose (`smoke.sh 1` 9/9 PASS).
> - **Tầng 2 (`./scripts/up.sh 2`, profile `extended`)**: thêm `inventory-service` (8817), `marketing-service` (8818), hoàn tiền, ca tiền mặt, giao hàng, `fact_cogs` — đã hoàn thiện mã nguồn & unit test (chưa chạy Compose do Docker daemon đang tắt).
> - **Tầng 3 (`./scripts/up.sh 3`, profile `full`)**: thêm `hr-service` (8820), đơn nhóm SSE `rt:group`, đặt bàn & đa chi nhánh, tách bill Largest Remainder, quiz khẩu vị, chiến dịch — đã hoàn thiện mã nguồn & unit test (chưa chạy Compose do Docker daemon đang tắt).

---

## 1. Yêu cầu máy

- **Docker Engine** ≥ 24.0 + **Docker Compose v2** (bật BuildKit).
- **RAM**: tối thiểu **8 GB** cho Tầng 1 (~6 GB RAM khi chạy đầy đủ 15 container; mỗi service Java giới hạn `mem_limit: 512m`, `-Xmx256m`; MySQL `768m`; Kafka `768m`; Redis `300m`).
- **Cổng host cần trống**: `8080` (Frontend Nginx), `8900` (API Gateway), `8761` (Eureka Dashboard). MySQL, Redis, Kafka và các service nghiệp vụ chỉ nằm trong mạng nội bộ `cafe-net`, không mở ra host.
- **Công cụ cho script kiểm thử**: `curl`, `jq`, `openssl`.

---

## 2. Khởi chạy nhanh từ bản clone mới

```bash
# 1. Sinh file .env với các bí mật ngẫu nhiên (không ghi đè nếu .env đã có)
./scripts/init-env.sh

# 2. Dựng toàn bộ hệ thống Tầng 1 (15 container) và chờ tất cả healthy
./scripts/up.sh 1

# 3. Chạy kiểm thử khói toàn luồng (9 bước: features, login, QR, idempotency, SSE, KDS, thanh toán, báo cáo, Kafka topics)
./scripts/smoke.sh 1
```

> **Lưu ý về Tầng 2 / Tầng 3**: Script hỗ trợ `./scripts/up.sh 2` (`APP_TIER=2`, profile `extended`) và `./scripts/up.sh 3` (`APP_TIER=3`, profile `full`), tuy nhiên các module tầng 2/3 (`inventory-service`, `marketing-service`, `hr-service`) hiện chưa được triển khai nên chỉ dùng `./scripts/up.sh 1`.

### Địa chỉ truy cập
- **Giao diện người dùng (Frontend Nginx)**: http://localhost:8080
- **API Gateway**: http://localhost:8900 (ví dụ: `GET http://localhost:8900/api/system/features`)
- **Eureka Dashboard**: http://localhost:8761

---

## 3. Tài khoản mẫu (chỉ dùng cho môi trường Demo / Dev)

> **CẢNH BÁO BẢO MẬT**: Các tài khoản dưới đây chỉ được nạp khi `APP_SEED=true` phục vụ demo đồ án. **Tuyệt đối không** dùng trong môi trường công khai. Đồng thời đặt `DEMO_ENDPOINTS=false` và `PAYMENT_MOCK_ENABLED=false` ở bất kỳ nơi nào người khác truy cập được (khi tắt, các endpoint `/api/payments/mock/**` trả `404` và `/internal/admin/consumers/**` bị vô hiệu hoá).

| Vai trò | Email | Mật khẩu mẫu | Quyền chính |
|---|---|---|---|
| `OWNER` | `admin@cafe.local` | `Demo@1234` | Toàn quyền (cố định) |
| `SHIFT_MANAGER` | `manager@cafe.local` | `Demo@1234` | Duyệt đơn, KDS, thu tiền, hoàn tiền, cấp mã xác nhận |
| `CASHIER` | `cashier@cafe.local` | `Demo@1234` | POS, xác nhận đơn, quản lý bàn, thu tiền |
| `BARISTA` | `barista@cafe.local` | `Demo@1234` | Màn hình pha chế KDS, báo hết món |
| `WAITER` | `waiter@cafe.local` | `Demo@1234` | POS, xác nhận đơn, giao món, quản lý bàn |
| `CUSTOMER` | `customer@cafe.local` | `Demo@1234` | Đặt món (QR/Pickup), xem đơn, địa chỉ |

---

## 4. Các script kiểm thử & trình diễn

```bash
# Smoke test toàn luồng (9 bước)
./scripts/smoke.sh 1

# Cân bằng tải (S2 / Lab 5): 100 request qua 2 bản product-service, tắt 1 bản rồi bật lại
./scripts/load-test.sh

# Chịu lỗi & phục hồi (S3): tắt payment-service (nhận 503 ErrorResponse), bật lại và thu tiền thành công
./scripts/kill-test.sh

# Giới hạn tần suất (S6): gửi dồn dập đăng nhập sai để thấy 429 RATE_LIMITED + Retry-After
./scripts/rate-limit-test.sh
```

Chạy toàn bộ kiểm thử đơn vị (không cần Docker):
```bash
cd backend && mvn -B test
cd ../frontend && npx vitest run && npm run build
```

---

## 5. Dừng và dọn dữ liệu

```bash
# Dừng mọi container (kể cả các profile) nhưng GIỮ LẠI dữ liệu MySQL/Redis/Kafka
docker compose --profile '*' down

# Dừng và XOÁ SẠCH volume dữ liệu (dùng khi muốn khởi tạo lại từ đầu hoặc sau khi đổi mật khẩu trong .env)
docker compose --profile '*' down -v
```

Để mở cổng gỡ lỗi MySQL (`127.0.0.1:3307`) và Redis (`127.0.0.1:6380`) cục bộ:
```bash
docker compose -f docker-compose.yml -f docker-compose.debug.yml up -d mysql redis
```

---

## 6. Xử lý sự cố thường gặp

1. **Lỗi `Bind for 0.0.0.0:8761` / `8900` / `8080 failed: port is already allocated`**:
   - Có container hoặc tiến trình khác đang giữ cổng. Kiểm tra bằng `docker ps` hoặc `ss -tulpn | grep -E '8080|8900|8761'` và dừng tiến trình cũ trước khi chạy `./scripts/up.sh 1`.
2. **Đổi mật khẩu trong `.env` nhưng MySQL báo `Access denied`**:
   - Script `deploy/mysql/init.sh` chỉ chạy khi volume `mysql-data` còn trống. Cần chạy `docker compose --profile '*' down -v` (lưu ý: sẽ xoá toàn bộ dữ liệu cũ) rồi chạy lại `./scripts/up.sh 1`.
3. **Thiếu RAM hoặc container bị OOMKilled**:
   - Đảm bảo máy có ít nhất 8 GB RAM trống và đóng các container không liên quan. Cấu hình hiện tại đã giới hạn mỗi service Java `512m` (`-Xmx256m`).
4. **Docker daemon chưa chạy**:
   - Khởi động Docker (`sudo systemctl start docker` trên Linux hoặc mở Docker Desktop) rồi kiểm tra `docker info`.
5. **Cảnh báo thông số Eureka khi demo**:
   - `docker-compose.yml` đặt `lease-renewal-interval=5s`, `lease-expiration-duration=15s` và `LoadBalancer cache TTL=5s` để chứng minh cân bằng tải & loại bỏ instance chết trong ~20 giây khi demo; môi trường sản phẩm nên tăng lên mặc định (30s/90s).

---

## 7. Bộ tài liệu dự án (`docs/`)

- [docs/plan.md](docs/plan.md) — Kế hoạch theo giai đoạn và tiến độ thực tế.
- [docs/architecture.md](docs/architecture.md) — Sơ đồ kiến trúc Mermaid, bảng service, Feign & Kafka.
- [docs/evidence.md](docs/evidence.md) — Bảng đối chiếu 16 yêu cầu của đề kèm bằng chứng chạy thật.
- [docs/contract-issues.md](docs/contract-issues.md) — Các điểm cần làm rõ/khác biệt giữa Hợp đồng và đặc tả Backend.
- [docs/report.md](docs/report.md) — Bản nháp báo cáo đồ án 10 chương.
- [docs/demo-script.md](docs/demo-script.md) — Kịch bản trình diễn 10 phút.
- [docs/defense-qa.md](docs/defense-qa.md) — 15 câu hỏi phản biện & đáp án dẫn chứng mã nguồn.
- [docs/cloud.md](docs/cloud.md) — Hướng dẫn triển khai Cloud (tuỳ chọn, ghi rõ trạng thái chưa thử).
- [docs/evidence/](docs/evidence/) — Đầu ra thật của các kịch bản kiểm thử.

