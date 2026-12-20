# Danh sách vấn đề & điểm cần làm rõ của Hợp đồng (Contract Issues)

Tài liệu ghi nhận các điểm mâu thuẫn hoặc chưa nêu rõ giữa Hợp đồng chung (H1–H8) và đặc tả Backend (B1–B15), kèm phương án đã chọn và ảnh hưởng tới Frontend. Quy tắc: **Hợp đồng chung (H) thắng khi mâu thuẫn; Yêu cầu của đề (B2) thắng nếu mâu thuẫn với Hợp đồng.**

---

## CI-01. Lý do tự huỷ đơn PENDING quá hạn (`TIMEOUT` vs `"Quán không phản hồi"`)
- **Vị trí**: H5.1 mục 5 vs B5.6.
- **Vấn đề**: H5.1 ghi `reason là TIMEOUT khi hệ thống huỷ`, trong khi B5.6 ghi `lý do “Quán không phản hồi”`.
- **Lựa chọn**: Giữ `reason = "TIMEOUT"` theo H5.1 để Frontend xử lý ổn định (và khớp quy tắc Hợp đồng thắng).
- **Ảnh hưởng Frontend**: Không cần sửa; Frontend hiển thị nhãn thân thiện khi thấy `TIMEOUT` hoặc hiển thị nguyên chuỗi.

## CI-02. Thời gian sống Access Token (`JWT_ACCESS_TTL`)
- **Vị trí**: H2/H3 vs B5.3.
- **Vấn đề**: H2 chỉ cố định JWT của GUEST là 4 giờ, không cố định TTL access token của CUSTOMER/nhân viên. B5.3 quy định 15 phút (`JWT_ACCESS_TTL`).
- **Lựa chọn**: Đặt mặc định 15 phút (900 giây) qua biến `JWT_ACCESS_TTL`, trả đúng số giây trong `AuthTokens.expiresIn`.
- **Ảnh hưởng Frontend**: Không ảnh hưởng vì Frontend tự refresh khi gặp `401 TOKEN_EXPIRED`.

## CI-03. Cổng truy cập Frontend & Gateway (8080 vs 8900)
- **Vị trí**: H1 vs B2 #3 / B12.2.
- **Vấn đề**: H1 ghi trình duyệt gọi `http://localhost:8900/api`. B12.2 quy định container `frontend` (Nginx cổng 8080) phục vụ React và proxy `/api/` tới `api-gateway:8900` (cùng nguồn, không cần CORS), đồng thời vẫn công bố cổng `8900` cho dev/script.
- **Lựa chọn**: Giữ nguyên cả hai: trong Compose, Nginx cổng `8080` proxy `/api/` sang `api-gateway:8900` (tắt buffering cho SSE) và gateway vẫn mở cổng `8900` kèm CORS dev cho `http://localhost:5173` và `http://localhost:3000`.
- **Ảnh hưởng Frontend**: Khi build Docker cho Frontend dùng `VITE_API_URL=/api` (hoặc mặc định `/api` trong Nginx) để cùng nguồn; khi chạy `npm run dev` trên máy dùng `http://localhost:8900/api`.

## CI-04. Cấu trúc thư mục gốc (`cafe-backend/` vs monorepo `backend/` + `frontend/`)
- **Vị trí**: B4 / B12.4 vs kho mã hiện có `/home/hoangclt/Downloads/laptrinhweb`.
- **Vấn đề**: Kho hiện tại đặt `backend/` và `frontend/` cùng cấp trong một repo gốc thay vì hai repo rời `cafe-backend/` và `../cafe-frontend`.
- **Lựa chọn**: Giữ nguyên monorepo: Maven đa module nằm trong `backend/` (gồm `cafe-common`, `cafe-events` và 13 service); `docker-compose.yml`, `deploy/`, `scripts/`, `docs/`, `.env.example` đặt tại thư mục gốc; `.env.example` đặt mặc định `FRONTEND_DIR=./frontend`.
- **Ảnh hưởng Frontend**: Không ảnh hưởng, đồng thời `scripts/up.sh 1` dựng được cả Frontend lẫn Backend ngay lập tức.

## CI-05. Định dạng mã lỗi `APPROVAL_REQUIRED` / `APPROVAL_INVALID` khi huỷ đơn ở Tầng 1 vs Tầng 2
- **Vị trí**: H5.1 mục 10, H6.4 vs B6.1.
- **Vấn đề**: B6.1 xếp phần kiểm tra `approvalCode` khi huỷ đơn đã PAID vào mở rộng tầng 2, trong khi H6.4 và Frontend đã hỗ trợ gửi `approvalCode` ở Tầng 1.
- **Lựa chọn**: Cho phép kiểm tra `REFUND_EXECUTE` hoặc `approvalCode` ngay từ Tầng 1 (khi `order-service` gọi `user-service /internal/approvals/consume`); phần tự tạo bản ghi `Refund` thực sự chạy khi `APP_TIER >= 2` (`payment-service` nghe `ORDER_STATUS_CHANGED`).
- **Ảnh hưởng Frontend**: Không ảnh hưởng; nút cấp mã xác nhận ở Admin và ô nhập mã ở Staff Orders hoạt động ngay từ Tầng 1.

