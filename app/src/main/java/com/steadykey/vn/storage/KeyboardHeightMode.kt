package com.steadykey.vn.storage

/**
 * Chế độ giao diện & cách bấm bàn phím:
 * - [LARGE]: Phím lớn chống run dành cho người bệnh Parkinson (mặc định).
 * - [STANDARD]: Chiều cao thông thường, cách bấm nhanh như bàn phím phổ thông.
 * - [PIXEL]: Sao chép giao diện Material You và cách hoạt động nhanh của bàn phím Pixel (Gboard).
 */
enum class KeyboardHeightMode(val prefValue: String, val displayLabel: String) {
    /** Phím lớn, khoảng cách rộng rãi để dễ bấm và giảm chạm trượt (mặc định). */
    LARGE("large", "Phím lớn Parkinson (58dp – 10 phím/hàng)"),

    /** Nửa bàn phím kiểu Swoosh: chỉ 5 phím/hàng (rộng gấp đôi), tự chuyển trái/phải. */
    HALF_QWERTY("half_qwerty", "Parkinson Nửa bàn phím (Half-QWERTY – siêu to)"),

    /** Chiều cao gọn gàng và cách bấm nhanh như bàn phím thông thường. */
    STANDARD("standard", "Chiều cao thông thường (47dp – gõ nhanh)"),

    /** Chế độ bàn phím Pixel (Gboard Material You) với thao tác gõ nhanh đầy đủ. */
    PIXEL("pixel", "Bàn phím Pixel / Gboard (gõ nhanh)");

    /** True ở các chế độ gõ nhanh thông thường (không dùng hành vi Parkinson). */
    val isFastNormalMode: Boolean
        get() = this == STANDARD || this == PIXEL

    /** True khi đang dùng bố cục nửa bàn phím Half-QWERTY kiểu Swoosh cho Parkinson. */
    val isHalfQwertyMode: Boolean
        get() = this == HALF_QWERTY

    /** True khi đang dùng giao diện và cách hoạt động kiểu Pixel / Gboard. */
    val isPixelMode: Boolean
        get() = this == PIXEL

    companion object {
        fun fromPrefValue(value: String?): KeyboardHeightMode {
            return entries.firstOrNull { it.prefValue == value } ?: LARGE
        }
    }
}
