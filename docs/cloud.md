# Triển khai Cloud & Compute (Yêu cầu 15 — Tuỳ chọn)

> **Trạng thái**: **CHƯA THỬ TRIỂN KHAI THẬT TRÊN CLOUD.**
> Tài liệu dưới đây là hướng dẫn dự kiến để triển khai hệ thống Tầng 1 lên một máy ảo Linux (VPS/VM) khi cần; chưa có địa chỉ công khai hay ảnh chụp kiểm chứng thực tế.

---

## 1. Cấu hình máy ảo khuyến nghị (Tầng 1)

- **CPU**: 4 vCPU
- **RAM**: 8 GB (thêm 2 GB swap để tránh OOM khi build image trực tiếp trên VM)
- **Ổ cứng**: 30 GB SSD
- **Hệ điều hành**: Ubuntu 24.04 LTS, cài Docker Engine ≥ 24.0 + Docker Compose v2.
- **Tường lửa (Security Group / UFW)**:
  - **Chỉ mở cổng**: `22` (SSH, giới hạn IP quản trị), `80` (HTTP redirect sang HTTPS), `443` (HTTPS).
  - **KHÔNG mở ra Internet**: `8761` (Eureka), `8900` (Gateway), `8080` (Frontend nội bộ), `3306` (MySQL), `6379` (Redis), `9092` (Kafka).

---

## 2. Cấu hình bảo mật bắt buộc trước khi chạy công khai

1. Sinh `.env` mới trên VM bằng `./scripts/init-env.sh` (không chép `.env` từ máy cá nhân).
2. Chỉnh trong `.env`:
   ```env
   APP_TIER=1
   APP_SEED=false
   DEMO_ENDPOINTS=false
   PAYMENT_MOCK_ENABLED=false
   PUBLIC_BASE_URL=https://moc-coffee.example.com
   ```
   *(Nếu chỉ dùng cho buổi bảo vệ công khai, có thể giữ `APP_SEED=true` nhưng phải đổi mật khẩu `OWNER` ngay sau khi khởi chạy và ghi chú rõ bản demo.)*
3. Trong `docker-compose.override.yml` trên VM, ràng buộc các cổng công bố chỉ lắng nghe trên `127.0.0.1`:
   ```yaml
   services:
     frontend:
       ports: ['127.0.0.1:8080:8080']
     api-gateway:
       ports: ['127.0.0.1:8900:8900']
     eureka-server:
       ports: ['127.0.0.1:8761:8761']
   ```

---

## 3. Reverse Proxy HTTPS (Caddy hoặc Nginx + Let's Encrypt)

Ví dụ cấu hình Caddy tự động cấp chứng chỉ TLS Let's Encrypt cho domain `moc-coffee.example.com`:

```caddyfile
moc-coffee.example.com {
    reverse_proxy 127.0.0.1:8080 {
        flush_interval -1
    }
}
```
- `flush_interval -1` đảm bảo luồng SSE (`/api/realtime/stream`) không bị gom đệm ở lớp TLS proxy.
- Toàn bộ lưu lượng `/api/**` đã được Nginx trong container `frontend` chuyển tiếp về `api-gateway:8900` (tắt buffering cho SSE).

---

## 4. Sao lưu & vận hành cơ bản

- Sao lưu MySQL định kỳ: `docker compose exec -T mysql mysqldump --all-databases -u root -p"$MYSQL_ROOT_PASSWORD" | gzip > backup-$(date +%F).sql.gz`.
- Log container đã giới hạn vòng xoay (`json-file`, `max-size: 10m`, `max-file: 3`) tránh đầy ổ cứng.
- Để nâng cấp lên môi trường sản phẩm thật, cần bổ sung: cụm MySQL/Redis/Kafka có nhân bản (HA), cổng thanh toán thật thay cho VietQR/ví mô phỏng, và hệ thống giám sát tập trung (Prometheus + Grafana + Loki).

