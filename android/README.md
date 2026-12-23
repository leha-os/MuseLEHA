# MuseLEHA 1.7.4 — mã nguồn

Master UI: logo Muse + chữ MuseLEHA + tên tài khoản hiện tại trên đầu,
nút **Đội Muse** ngay header (1 chạm mở tự order việc/phối hợp), hàng
avatar tài khoản ngay dưới (chạm chuyển ngay, không load lại/giữ nháp).
Mô hình đơn giản: **1 tài khoản = 1 Muse**, không thanh bên, không
lưu chat riêng, không thanh gợi ý. Mọi nút/menu đều có icon vector + nhãn tiếng
Việt, menu nhóm Trang/Tự động/Dữ liệu/Quản lý. Giao diện sáng/tối đổi
tại chỗ không load lại trang. Font Be Vietnam Pro đóng gói sẵn (OFL).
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

## Build (không Gradle, không thư viện ngoài)
JDK 17 tại `~/jdk`, Android SDK `~/Android/Sdk` (build-tools 35.0.0,
platform android-34): `cd src && ./build.sh`. Keystore CN=Le Ha ở
`../signing/` không bao giờ vào source zip. APK ở
`../delivery/MuseLEHA-1.7.4.apk`.

Package `com.leha.museleha`, versionName 1.7.4, versionCode 15,
minSdk 26, targetSdk 34. by Le Ha

**Xoá (1.7.4)**: nhấn giữ tab tài khoản hoặc Menu Quản lý > Quản lý
tài khoản > biểu tượng thùng rác để xoá hẳn tài khoản (đăng nhập/hồ
sơ/lịch của ô đó bị xoá, ô trống được +Thêm dùng lại; xoá tài khoản
cuối cùng giữ 1 ô trống mới). Kết nối xoá được trong chi tiết kết nối
(nhấn giữ dòng kết nối), phiên đăng nhập của kết nối bị xoá.
