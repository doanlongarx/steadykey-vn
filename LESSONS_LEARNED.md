# LESSONS LEARNED — SteadyKey VN (Parkinson Keyboard)

> Bản hoàn chỉnh mới nhất: **`v0.4.3`** · Repo: `doanlongarx/steadykey-vn`

## Kinh nghiệm kỹ thuật quan trọng (Tránh gặp lại lỗi cũ)

1. **Làm mờ nền (Hardware Blur) trên Android 12+ (API 31+)**:
   - **KHÔNG dùng `FLAG_BLUR_BEHIND` / `blurBehindRadius`** vì sẽ làm mờ toàn bộ màn hình phía trên bàn phím (`v0.3.7`).
   - Phải dùng theme riêng `Theme.SteadyKeyVN.Ime` (`windowIsTranslucent = true`, `navigationBarColor = transparent`) và gọi `setBackgroundBlurRadius()` **chỉ trên `decorView`** sau khi `ViewRootImpl` đã attach.
   - **Lỗi mất hiệu ứng blur (biến thành trong suốt hẳn)** khi mở lại bàn phím, đổi mức mờ 75%, hoặc mở thanh cài đặt nhanh (`v0.3.10`, `v0.4.2`):
     - Phải xóa cache `blurRegions` trong `onWindowHidden()`.
     - Đồng bộ lại `BackgroundBlurDrawable` qua **2 khung hình VSYNC thực sự (`postOnAnimation`)** tại `onWindowShown` / `onStartInputView`, sau animation trượt lên (~140ms) và mỗi khi đổi kích thước/nhấn nút Mờ.
2. **Bàn phím che mất khung chat/comment trên trình duyệt (Facebook trên Cốc Cốc, Chrome...) (`v0.3.9`)**:
   - Không bật chế độ floating overlay cho ô nhập web (`WEB_EDIT_TEXT`, ô nhiều dòng, `IME_ACTION_GO`) để trình duyệt luôn đẩy khung nhập lên trên bàn phím.
3. **Ô phóng to phím (Key Preview Popup) (`v0.3.8`)**:
   - Không ép nền đen cứng; luôn đồng bộ đúng màu giao diện bàn phím đang chọn.
4. **Tự động bật/tắt Chế độ máy bay ngay cả khi KHÓA / TẮT MÀN HÌNH (`v0.4.0`, `v0.4.1`)**:
   - Dùng `AlarmManager.setAlarmClock` để vượt Doze/EMUI/MIUI.
   - Mở `AirplaneWakeActivity` + `WakeLock` đánh thức màn hình, bật `flagRetrieveInteractiveWindows` + `GLOBAL_ACTION_QUICK_SETTINGS` (kèm vuốt góc trên phải làm fallback trên EMUI/MIUI) để tự bấm nút Chế độ máy bay trên màn hình khóa.
5. **Ô nhập ngang (`Gõ nội dung tại đây`) (`v0.4.3`)**:
   - Cho phép chạm/kéo con trỏ tới bất kỳ vị trí nào giữa câu để sửa/chèn chữ Telex giữa câu, kèm 2 nút `◀ ▶` dịch từng ký tự và giữ nguyên cả câu khi bấm `Nhập`.
