# MuseLEHA 1.9.15 — mã nguồn (Android, chuyên Muse)

Master UI: chỉ một hàng tab tài khoản trên cùng (avatar logo Muse +
tên từng Muse **Inter Bold**, nhãn % token còn lại tự đọc nền theo
từng tài khoản khi mở/chuyển tab/trang tải xong, **Tải lại**/Menu gọn
bên phải; **Quay lại** là phím/gesture hệ thống, **Thêm tài khoản**
nằm đầu Menu → Tài khoản) — không thanh bên trái,
không thanh tiêu đề/app-name, không nút Đội Muse trên header (Đội
Muse nằm trong Menu → Đội Muse & việc). Font Inter
Regular/SemiBold/Bold (SIL OFL 1.1, đủ dấu tiếng Việt) toàn app. Chạm tab chuyển ngay không load
lại/giữ nháp; nhấn giữ kéo thả đổi thứ tự tab (lưu bền). Trang không
bao giờ tự tải lại (lỗi trang/renderer dừng/đóng popup đăng nhập chỉ
hiện lựa chọn Tải lại thủ công). Link Google Drive chạm trong chat
tải nền ngay (chip tiến trình + thông báo, không sheet che màn hình,
giữ tên file gốc). Mô hình đơn giản: **1 tài khoản = 1 Muse**, không
lưu chat riêng, không thanh gợi ý. Mọi nút/menu đều có icon vector +
nhãn tiếng Việt đầy đủ, menu nhóm Tài khoản/Đội Muse & việc/Trang/
Tự động & thông báo/Dữ liệu/Hệ thống dạng lưới 2 cột gọn. Giao diện sáng/tối đổi tại chỗ không load lại trang.
Tối đa 15 tài khoản (15 tiến trình `:acc01`…`:acc15`, mỗi tài khoản thư
mục WebView riêng); cài đè giữ nguyên đăng nhập/cài đặt/ghi chú/avatar/
lịch. Dữ liệu cũ của tính năng đã bỏ được bỏ qua an toàn, không xoá
tài khoản/đăng nhập.

**Đội Muse phối hợp**: quy trình Làm → Kiểm chéo theo checklist → Chốt
final (vai chọn theo tài khoản), tự đánh thức theo lịch, gửi file qua
lại, tối đa 2 vòng mặc định, cổng duyệt của Ha trước khi gửi ra ngoài,
mẫu quy trình 1 chạm, nhật ký từng bước.

**Tự duyệt ngầm** là chức năng bật/tắt theo từng tài khoản trong menu
Tự động, **mặc định tắt** (không tự bật); khi bật thì tự duyệt trừ
thanh toán/mua hàng (hộp thanh toán luôn hiện để Ha tự quyết), có nhật
ký từng lần duyệt. Tự tải đúng tên file (không `.bin`), lịch đúng ngày
giờ kèm file, sao lưu/khôi phục giữ phiên đăng nhập (mật khẩu tuỳ chọn
AES-256-GCM MLEHA1), sao lưu tự động, khoá PIN/vân tay, nhân bản cấu
hình, cửa sổ riêng/PiP.

## Build (không Gradle; hai jar AndroidX vendor trong `vendor/`)
JDK 17 tại `~/jdk`, Android SDK `~/Android/Sdk` (build-tools 35.0.0,
platform android-34): `cd android && ./build.sh`. Từ 1.9.14 build
đóng gói androidx.webkit 1.12.1 + annotation-jvm 1.8.1 từ
`vendor/` (Apache-2.0, hash kiểm trong build.sh, xem
`vendor/PROVENANCE.md`) để proxy Android áp thật theo từng tiến
trình tài khoản (ProxyController) + script danh tính document-start. Keystore CN=Le Ha ở
`../signing/` không bao giờ vào source zip. APK ở
`../delivery/MuseLEHA-1.9.15.apk`.

Package `com.leha.museleha`, versionName 1.9.15, versionCode 42,
minSdk 26, targetSdk 34. by Le Ha

**Xoá tài khoản**: nhấn giữ tab tài khoản hoặc Menu Tài khoản > Quản lý
tài khoản > biểu tượng thùng rác để xoá hẳn tài khoản (đăng nhập/hồ
sơ/lịch của ô đó bị xoá, ô trống được Thêm tài khoản dùng lại; xoá tài khoản
cuối cùng giữ 1 ô trống mới).

**1.8.16 chuyên Muse**: bỏ hẳn app khác (Gemini/Meta AI/ChatGPT),
Kết nối/connectors (Vault) và Thư viện chung khỏi APK Android để
giảm lag; Đội Muse phối hợp giữ nguyên nhưng chỉ gồm các Muse.
Tài khoản cũ mang app khác tự chuyển về Muse, trang chủ app cũ
không mở lại; sao lưu cũ chứa thư viện vẫn khôi phục được (phần
thư viện bỏ qua). Desktop không đổi.
