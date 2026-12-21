# SteadyKey VN

Bàn phím Android tiếng Việt (Telex) viết bằng Kotlin + Custom Canvas (`InputMethodService`), tối ưu trợ năng cho người mắc bệnh Parkinson, đồng thời hỗ trợ chế độ gõ nhanh thông thường, chế độ Pixel/Gboard, bảng icon/emoji/kaomoji kiểu Laban Key và cập nhật trực tiếp qua GitHub Releases.

## Các chế độ bàn phím
- **Phím lớn Parkinson (`LARGE` – 58dp):** Chống chạm đa điểm/lòng bàn tay, nhận phím khi nhả tay, biên phím chặt, thanh cài đặt nhanh ẩn sau bánh răng trên phím `?123`.
- **Chiều cao thông thường (`STANDARD` – 47dp):** Gõ nhanh 2 ngón (multi-touch rollover), `Shift + chữ`, bắt khe phím, vuốt `Space` di chuyển con trỏ, bảng emoji/kaomoji kiểu Laban Key.
- **Bàn phím Pixel / Gboard (`PIXEL`):** Giao diện Material You phẳng, thanh công cụ gọn phía trên, gợi ý số `1–0` hàng đầu, nút pill `?123`/`Enter`, icon vector, vuốt `Space`, bảng emoji/kaomoji.

## Giao diện & Tính năng
- 5 giao diện: **Nền tối**, **Xanh lục lam**, **Phím tròn Pebble (Xám–Xanh)**, **Nền sáng**, **Vàng–Đen**.
- Chỉnh độ trong suốt riêng cho **mặt phím (0–90%)** và **nền bàn phím (0–100%)** trên mọi giao diện.
- **Làm mờ nền (Blur)** bằng phần cứng trên Android 12+ (API 31+) và màn hình cài đặt kiểu Control Center kính mờ.
- Tùy chọn bật/tắt & đổi **8 màu nhấn phím**, chỉnh **độ mạnh rung (10–100%)**.
- **Bảng nội dung gõ khi xoay ngang** (bấm `Nhập ↵` để chèn vào ô đang chọn).
- **Direct Boot aware** (`Device Protected Storage`), tự động tắt composing/gợi ý ở ô mật khẩu.
- **Cập nhật trực tiếp trong ứng dụng** từ GitHub Releases (`doanlongarx/steadykey-vn`).

## Build & Phát hành
```powershell
# Build debug APK và chạy unit test
.\gradlew.bat testDebugUnitTest assembleDebug

# Phát hành phiên bản mới (tự động build, test, commit, push & tạo GitHub Release đính kèm APK)
.\scripts\publish-release.ps1 -VersionName "0.2.1" -Notes "Mo ta thay doi"
```

## Quyền riêng tư
Xử lý cảm ứng, bộ gõ Telex và bảng emoji chạy **100% offline**. Ứng dụng chỉ kết nối mạng đến `api.github.com` / GitHub Releases khi người dùng chủ động bấm **Kiểm tra** trong màn hình Cài đặt.
