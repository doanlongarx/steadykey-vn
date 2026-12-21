package com.steadykey.vn.storage

/**
 * Chế độ tương tác giữa lớp nền kính mờ (Blur/Trong suốt) của bàn phím với ứng dụng phía dưới:
 * - [SMART]: Tự động xuyên kính (thấy app chạy lờ mờ dưới bàn phím) ở ô tìm kiếm/web,
 *   và tự đẩy khung chat lên ở Zalo/Messenger/SMS để không che ô nhập ở đáy màn hình.
 * - [ALWAYS_GLASS]: Luôn vẽ bàn phím dạng kính mờ nổi trên mọi ứng dụng — vuốt màn hình luôn thấy
 *   nội dung app chạy lờ mờ xuyên qua nền bàn phím như nhìn qua kính.
 * - [PUSH_UP]: Luôn đẩy khung ứng dụng lên trên bàn phím theo chuẩn Android.
 */
enum class GlassOverlayMode(val prefValue: String, val displayLabel: String, val shortLabel: String) {
    SMART(
        "smart",
        "Tự động (Xuyên kính web/tìm kiếm • Đẩy khung chat)",
        "Tự động (Kính + Chat)"
    ),
    ALWAYS_GLASS(
        "always_glass",
        "Luôn xuyên kính (Mọi app chạy lờ mờ dưới bàn phím)",
        "Luôn xuyên kính"
    ),
    PUSH_UP(
        "push_up",
        "Luôn đẩy khung ứng dụng lên (chuẩn Android)",
        "Luôn đẩy khung lên"
    );

    companion object {
        fun fromPrefValue(value: String?): GlassOverlayMode {
            return entries.firstOrNull { it.prefValue == value } ?: SMART
        }
    }
}
