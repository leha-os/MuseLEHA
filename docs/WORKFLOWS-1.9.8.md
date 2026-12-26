# Đội Muse — 6 workflow tự động tối ưu token (1.9.10)

Mẫu có sẵn trong Đội Muse (Android + Desktop), theo thói quen của
chị Ha, do Muse Main gửi. Chọn mẫu là điền sẵn kích hoạt, các
bước, vai trò Làm/Kiểm chéo/Chốt final, cổng duyệt và mẫu báo cáo
ba mục (đã làm; chưa làm cần chốt; tạm dừng chờ thông báo).

1. **Brief một lượt tới final** — một brief sống, một số phiên
   bản, một đầu mối; bổ sung gộp vào cùng brief; bàn giao kèm
   hash/test; chị duyệt final/up mới publish.
2. **Gom bổ sung theo phiên bản** — ảnh/nhận xét/lỗi mới phân
   loại ngay, gộp vào bản đang làm, không mở việc rời.
3. **Ảnh lỗi thành brief sửa** — ảnh + nguyên nhân từ
   source/log + nghiệm thu đúng cảnh, chụp lại kèm số đo.
4. **Điều phối theo token** — token bổ sung/vô hạn trước, hạn
   mức tuần sau; tránh Off/0%/đang streaming; đọc token nhẹ.
5. **Kiểm chéo/bàn giao chuẩn bằng chứng** — hash/phiên bản/nền
   trước, test độc lập, đối chiếu từng yêu cầu đạt/chưa đạt.
6. **Theo dõi điểm chặn duyệt** — ai duyệt, duyệt gì, việc nào
   chưa bắt đầu; không nhắc lặp, chưa duyệt chưa triển khai.

## Trạng thái và router

- Trạng thái workflow: Chờ duyệt, Đang làm, Chờ kiểm chéo, Chờ
  chị chốt, Hoàn tất, Tạm dừng.
- Thẻ tài khoản hiện badge token bổ sung/vô hạn đứng đầu rồi hạn
  mức tuần, cùng trạng thái Off.
- Router chỉ **đề xuất** phân vai theo token/Off đã lưu (loại
  tài khoản Off và 0% cả hai chỉ số; token chưa đọc không coi
  là 0%). **Chị bấm "Chị bấm giao việc theo đề xuất" mới giao
  việc** — không tự gửi việc, tự up, tự thanh toán hay tự xóa.
  Chị cũng có thể tự chọn phân vai trong màn sửa quy trình.
- Cổng an toàn giữ nguyên: thanh toán, xóa dữ liệu, đăng
  nhập/đổi mật khẩu, up/publish, gửi ra ngoài và thay đổi phạm
  vi đã chốt phải có duyệt rõ.
