# Mộc Coffee - Frontend Web Application

Đồ án cuối môn "Chuyên đề Lập trình Web 2" - Xây dựng frontend quán cà phê **Mộc Coffee** bằng React 18, Vite, TypeScript, Tailwind CSS, TanStack Query và Zustand.

## Các tính năng chính
- **Khách hàng**: Xem thực đơn, lọc theo danh mục, thêm món vào giỏ hàng, đặt hàng (tại quán hoặc mang đi) với cơ chế Idempotency Key, theo dõi trạng thái đơn hàng (với polling thời gian thực), xem lịch sử đơn hàng và quản lý tài khoản.
- **Nhân viên (STAFF)**: Bảng làm việc xử lý đơn theo từng bước trạng thái (Mới -> Đang pha chế -> Sẵn sàng).
- **Quản trị viên (ADMIN)**: Trang tổng quan thống kê số liệu kinh doanh.
- **Chế độ giả lập (MSW)**: Hỗ trợ chạy độc lập không cần backend thông qua Mock Service Worker.

---

## Hướng dẫn chạy dự án

### 1. Cài đặt thư viện
```bash
cd frontend
npm install
```

### 2. Chạy môi trường phát triển (Mock Mode)
```bash
npm run dev
```
Mở trình duyệt tại `http://localhost:3000`. Bạn có thể đăng nhập bằng các tài khoản demo:
- **Khách hàng**: `customer@cafe.local` / `Demo@1234`
- **Nhân viên**: `staff@cafe.local` / `Demo@1234`
- **Quản trị**: `admin@cafe.local` / `Demo@1234`

### 3. Build Production
```bash
npm run build
```

---

## Triển khai Docker & Nginx

### Dockerfile (trong thư mục `frontend/`)
```dockerfile
# Stage 1: Build
FROM node:22-alpine AS builder
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
RUN npm run build

# Stage 2: Nginx
FROM nginx:1.27-alpine
COPY --from=builder /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
```

### Nginx Config (`nginx.conf`)
```nginx
server {
    listen 80;
    server_name localhost;

    location / {
        root /usr/share/nginx/html;
        index index.html index.htm;
        try_files $uri $uri/ /index.html;
    }

    location /api/ {
        resolver 127.0.0.11 valid=10s;
        set $upstream_gateway http://api-gateway:8900;
        proxy_pass $upstream_gateway;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_read_timeout 30s;
    }

    location ~* \.(js|css|woff2|png|jpg|svg)$ {
        root /usr/share/nginx/html;
        expires 1y;
        add_header Cache-Control "public, immutable";
    }
}
```

### Docker Compose snippet:
```yaml
frontend:
  build: ./frontend
  ports: ["3000:80"]
  depends_on:
    api-gateway:
      condition: service_healthy
  restart: unless-stopped
  networks: [cafe-net]
```
