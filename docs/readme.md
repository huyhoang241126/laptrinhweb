# Mộc Coffee System

Hệ thống quản lý backend microservices cho quán cà phê "Mộc Coffee", bao gồm đầy đủ các tính năng phục vụ đồ án cuối môn "Chuyên đề Lập trình Web 2".

## 1. Yêu cầu hệ thống

- __Docker Engine__: Bản 24.0 trở lên.
- __Docker Compose__: Bản 2.20 trở lên.
- __RAM__: Khuyến nghị tối thiểu 8GB để chạy ổn định toàn bộ microservices.
- __Cổng__: Đảm bảo các cổng `3000`, `8900`, `8761` đang trống trên máy host.

## 2. Thiết lập ban đầu

Trước khi khởi chạy, bạn cần tạo file `.env` từ file mẫu:

```bash
# Copy file mẫu
cp .env.example .env
```

__Lưu ý__: Hãy mở `.env` và kiểm tra các giá trị cấu hình (đặc biệt là `JWT_SECRET`). Bạn có thể tạo secret mới bằng lệnh:

```bash
openssl rand -base64 48
```

## 3. Khởi chạy hệ thống

### Chạy hệ thống bình thường

Chạy lệnh sau để khởi động toàn bộ hệ thống dưới chế độ "detached":

```bash
docker compose up --build -d
```

### Chạy chế độ Debug (mở port các service)

Để debug từng service thông qua Postman hoặc IDE, hãy dùng thêm file `compose.debug.yaml`:

```bash
docker compose -f compose.yaml -f compose.debug.yaml up --build -d
```

## 4. Địa chỉ truy cập

Sau khi hệ thống khởi động hoàn tất (chờ khoảng 1-2 phút), bạn có thể truy cập:

- __API Gateway__: `http://localhost:8900`
- __Eureka Dashboard__: `http://localhost:8761` (theo dõi trạng thái các service)
- __Frontend__: `http://localhost:3000` (đã được cấu hình trong `compose.yaml`)

## 5. Tài khoản demo (được tạo tự động)

Hệ thống tự động tạo 3 tài khoản khi chạy lần đầu:

- __Admin__: `admin@cafe.local` / `Demo@1234`
- __Staff__: `staff@cafe.local` / `Demo@1234`
- __Customer__: `customer@cafe.local` / `Demo@1234`

## 6. Kiểm tra hệ thống (Smoke Test)

Để kiểm tra nhanh xem các service đã kết nối với nhau chưa, hãy chạy script smoke test:

```bash
chmod +x scripts/smoke-test.sh
./scripts/smoke-test.sh
```

## 7. Các lệnh quản lý Docker

- __Xem trạng thái các container__:

  ```bash
  docker compose ps
  ```

- __Xem log của một service cụ thể__ (ví dụ: order-service):

  ```bash
  docker compose logs -f order-service
  ```

- __Dừng hệ thống__:

  ```bash
  docker compose down
  ```

- __Dừng và xóa toàn bộ dữ liệu (Reset DB)__:

  ```bash
  docker compose down -v
  ```

## 8. Xử lý sự cố thường gặp

1. __Thiếu RAM__: Nếu các service khởi động chậm hoặc bị crash, hãy kiểm tra lại cấu hình `JAVA_TOOL_OPTIONS` trong `compose.yaml` (mặc định giới hạn ở 256MB/service).
2. __Cổng bị chiếm__: Nếu port `8900` hoặc `8761` báo bận, hãy kiểm tra tiến trình đang chạy bằng lệnh `sudo lsof -i :<cổng>` và tắt tiến trình đó.
3. __Service không thấy nhau__: Đảm bảo tất cả các container đều nằm trong cùng mạng `cafe-net` (đã khai báo trong `compose.yaml`).
