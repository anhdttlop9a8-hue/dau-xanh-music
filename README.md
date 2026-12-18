# Đậu xanh

Ứng dụng nghe nhạc trên Android (hỗ trợ phát nhạc offline, module nguồn nhạc `.mochypck`, lời bài hát đồng bộ & dịch song ngữ, Audio Pass, Equalizer, hẹn giờ tắt fade-out và tự động cập nhật trong ứng dụng).

- **Bản quyền:** © Tuấn Anh
- **Tải bản mới nhất:** [Releases Latest](https://github.com/anhdttlop9a8-hue/dau-xanh-music/releases/latest)

---

## Lịch sử phiên bản & Link tải cập nhật

| Phiên bản | Ngày cập nhật | Ghi chú thay đổi | Link tải trực tiếp |
|---|---|---|---|
| **v2.0.0** | 19/12/2026 | - **Big Update trải nghiệm người mới:** Onboarding rút gọn 2 bước, Cài đặt gom 6 mục cốt lõi + mục Nâng cao (Pro), thoát iPod về trình phát mặc định 1 chạm, chuẩn hóa Tiếng Việt.<br>- **Trang chủ & Dịch lời:** Đưa Thịnh hành & Bài mới phát hành lên đầu trang (dù chưa đăng nhập); tự dịch nhạc ngoại sang Tiếng Việt, nút `Dịch VI` / `Phiên âm` / `Thẻ Story` ngay mặt tiền màn hình lời.<br>- **Âm thanh TikTok Punch, Slowed+Reverb & Crossmix Apple Music:** preset mastering nảy/rõ giọng kiểu TikTok, nút Shazam ngay thanh Tìm kiếm, thanh lời nổi có nút `×` + vùng xóa rộng, Widget Đậu xanh mới.<br>- **Cộng đồng & Admin:** Đăng nhập, xem mọi người đang nghe gì, tổng thời gian nghe, Top bài hot trong app và Admin gửi thông báo hàng loạt. | [Tải arm64 (khuyên dùng)](https://github.com/anhdttlop9a8-hue/dau-xanh-music/releases/download/v2.0.0/dauxanh-2.0.0-arm64.apk) · [Tải universal](https://github.com/anhdttlop9a8-hue/dau-xanh-music/releases/download/v2.0.0/dauxanh-2.0.0-universal.apk) |
| **v1.0.4** | 17/12/2026 | - **Tăng tốc & ổn định dịch lời bài hát:** chuyển sang POST song song, tự khử trùng điệp khúc (giảm 40–60% tải), xoay vòng 3 endpoint dự phòng, chia đôi thông minh thay vì bắn lẻ từng dòng và hiển thị bản dịch ngay khi từng cụm xong.<br>- **Mặc định dịch mọi ngôn ngữ về Tiếng Việt (`vi`)** và tắt bước dò phụ đề YouTube chậm mặc định để bấm dịch là ra ngay. | [Tải arm64 (khuyên dùng)](https://github.com/anhdttlop9a8-hue/dau-xanh-music/releases/download/v1.0.4/dauxanh-1.0.4-arm64.apk) · [Tải universal](https://github.com/anhdttlop9a8-hue/dau-xanh-music/releases/download/v1.0.4/dauxanh-1.0.4-universal.apk) |
| **v1.0.3** | 17/12/2026 | - Thêm hiệu ứng **Dynamic Pill Popup** khi kết nối tai nghe Bluetooth / tai nghe dây / loa / USB DAC kèm sóng âm 3 cột xanh matcha, hiển thị % pin Bluetooth và tự nhớ/khôi phục âm lượng riêng theo từng thiết bị.<br>- Nâng cấp **Hẹn giờ tắt (Sleep Timer)** với hiệu ứng giảm âm lượng mượt (fade-out) 10 giây cuối trước khi tạm dừng và tự khôi phục âm lượng.<br>- Tối ưu **Preload thông minh**: tự tải trước ảnh bìa 2 bài kế tiếp và lời bài hát bài tiếp theo để chuyển bài mượt tức thì. | [Tải arm64 (khuyên dùng)](https://github.com/anhdttlop9a8-hue/dau-xanh-music/releases/download/v1.0.3/dauxanh-1.0.3-arm64.apk) · [Tải universal](https://github.com/anhdttlop9a8-hue/dau-xanh-music/releases/download/v1.0.3/dauxanh-1.0.3-universal.apk) |
| **v1.0.2** | 17/12/2026 | - Tách hoàn toàn danh sách module (`catalog.json`, `essentials.json`) và khóa ký ECDSA P-256 sang repo riêng `dau-xanh-music`.<br>- Ứng dụng hoạt động và quản lý độc lập 100%, không còn phụ thuộc repo gốc. | [Tải dauxanh-1.0.2-universal.apk](https://github.com/anhdttlop9a8-hue/dau-xanh-music/releases/download/v1.0.2/dauxanh-1.0.2-universal.apk) |
| **v1.0.1** | 17/12/2026 | - Đồng bộ toàn bộ tên hiển thị sang **Đậu xanh** (325 file ngôn ngữ).<br>- Cập nhật thông tin bản quyền **© Tuấn Anh** và liên kết về repo `dau-xanh-music`.<br>- Giữ nguyên 100% giao diện, tính năng và hỗ trợ tự cập nhật từ v1.0.0. | [Tải dauxanh-1.0.1-universal.apk](https://github.com/anhdttlop9a8-hue/dau-xanh-music/releases/download/v1.0.1/dauxanh-1.0.1-universal.apk) |
| **v1.0.0** | 17/12/2026 | - Phiên bản đầu tiên của **Đậu xanh** (`com.dauxanh.music`).<br>- Thiết kế logo mới (hạt đậu xanh + sóng âm) đồng bộ cả splash, notification và tùy biến màu icon.<br>- Tích hợp cơ chế tự động kiểm tra và cài đặt bản cập nhật mới trong ứng dụng. | [Tải dauxanh-1.0.0-universal.apk](https://github.com/anhdttlop9a8-hue/dau-xanh-music/releases/download/v1.0.0/dauxanh-1.0.0-universal.apk) |

---

## Hướng dẫn cập nhật trên điện thoại
1. Cài bản mới nhất bằng link tải APK ở bảng trên (bản **arm64** nhẹ và tối ưu cho đa số điện thoại Android hiện nay; bản **universal** hỗ trợ mọi máy `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`).
2. Khi có phiên bản mới, mở ứng dụng **Đậu xanh** -> thông báo cập nhật sẽ tự hiển thị, bấm **Cập nhật ngay** để tự tải và cài đè mà không mất dữ liệu thư viện.
