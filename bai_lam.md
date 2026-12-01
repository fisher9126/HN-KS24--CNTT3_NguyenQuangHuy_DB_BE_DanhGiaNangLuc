# Bài làm CinemaBox – Database + Backend

Họ tên:
Mã sinh viên:
Lớp:

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [ ] I1  - [ ] I2  - [ ] I3  - [ ] Endpoint GET /api/movies/{id}/showtimes
- [ ] F1  - [ ] F2  - [ ] F3  - [ ] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có):

## Pha 2 (được dùng AI)

Đã làm: POST /api/bookings (4.3.1), xử lý đồng thời (4.3.2), test (4.3.3), và cả bốn phần nâng cao 4.3.4 a, b, c, d.

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

Chốt chặn chính nằm ở cơ sở dữ liệu: ghế được trừ bằng một câu `update showtimes set available_seats = available_seats - :qty where id = :id and available_seats >= :qty`. Câu lệnh này kiểm tra và trừ trong cùng một thao tác nguyên tử, nên nếu hai request cùng tranh ghế cuối thì chỉ một request trừ được (số dòng cập nhật = 1), request còn lại nhận 0 dòng và trả 409 NOT_ENOUGH_SEATS. Cách này không có khoảng hở "đọc số ghế rồi mới trừ" như `findById` rồi `setAvailableSeats`. Ngoài ra, mỗi suất chiếu có một khoá `ReentrantLock` trong ứng dụng, bọc cả chuỗi trừ ghế, thanh toán, lưu vé. Khoá này không bảo vệ tính đúng đắn (đã có câu update), mà để request hợp lệ không bị từ chối nhầm: nếu không có khoá, một request sắp bị thanh toán từ chối đang giữ ghế tạm thời có thể làm request hợp lệ khác nhận 409 dù cuối cùng ghế vẫn còn. Khoá chỉ dùng được vì ứng dụng chạy một tiến trình với H2 trong bộ nhớ. Thêm ràng buộc `check (available_seats >= 0)` ở `schema.sql` để cơ sở dữ liệu tự chặn số ghế âm. Kiểm chứng bằng `DatVeDongThoiTest`: 30 request cùng lúc vào suất 10 ghế cho đúng 10 vé 201 và 20 lỗi 409, ghế về 0.

### Cách bạn hoàn tác khi thanh toán lỗi

Không giữ một transaction dài suốt lúc gọi cổng thanh toán (mỗi lần gọi mất khoảng 80 ms, sẽ giữ khoá dòng và giữ kết nối lâu). Thay vào đó chia thành các transaction ngắn: (1) trừ ghế, commit; (2) gọi `PaymentGateway.charge` ngoài transaction; (3) lưu vé CONFIRMED, commit. Nếu bước 2 ném `PaymentFailedException` (hoặc bất kỳ `RuntimeException` nào), hoặc bước 3 lỗi, ứng dụng chạy một transaction bù để cộng lại đúng số ghế đã trừ, rồi ném lại lỗi để trả 402 PAYMENT_FAILED. Vì vé chỉ được lưu sau khi thanh toán thành công nên không có vé CONFIRMED nào của lần đặt lỗi. Hạn chế: nếu tiến trình chết đúng giữa bước 1 và bước bù thì ghế bị trừ mà không hoàn lại. Kiểm chứng bằng test `thanhToanBiTuChoi_hoanTacDuLieu`.

Huỷ vé (`POST /api/bookings/{id}/cancel`) làm trong một transaction: đổi trạng thái bằng `update bookings set status = 'CANCELLED' where id = :id and status = 'CONFIRMED'` rồi cộng ghế. Nhờ điều kiện trạng thái trong câu update, hai request huỷ cùng một vé chỉ có một request thành công, ghế không bị cộng hai lần.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

`DatVeTest`
- `datVeHopLe_truGheVaLuuVeDungTien`: đặt hợp lệ trả 201, đúng tiền, status CONFIRMED, có paymentRef bắt đầu bằng PAY-, ghế giảm đúng, có một vé CONFIRMED.
- `khachGold_giam5PhanTramLamTronXuong`: khách GOLD được giảm 5%, làm tròn xuống (100001 x 3 -> 285002).
- `thanhToanBiTuChoi_hoanTacDuLieu`: số tiền vượt hạn mức trả 402 PAYMENT_FAILED, số ghế giữ nguyên, không có vé nào được lưu.
- `khongDuGhe_409_khongDoiDuLieu`: đặt nhiều hơn số ghế còn lại trả 409 NOT_ENOUGH_SEATS, dữ liệu không đổi.
- `datDungBangSoGheConLai_roiHetGhe`: đặt đúng bằng số ghế còn lại thành công, đặt thêm sau đó bị 409.
- `duLieuSai_400_validationFailed`: quantity 0 và 6, thiếu customerId, thiếu quantity trả 400 VALIDATION_FAILED đúng tên trường; JSON hỏng trả 400 BAD_REQUEST; dữ liệu không đổi.
- `khachHoacSuatKhongTonTai_404`: khách hoặc suất không tồn tại trả 404 NOT_FOUND, dữ liệu không đổi.
- `huyVe_traGheVaDoiTrangThai`: huỷ vé trả 200, status CANCELLED, ghế được trả lại.
- `huyVeHaiLan_409_khongTraGheLanHai`: huỷ lần hai trả 409 INVALID_STATE, ghế không bị cộng thêm.
- `huyVeKhongTonTai_404`: huỷ vé không tồn tại trả 404.
- `coSoDuLieuTuChanSoGheAm`: cập nhật `available_seats = -1` trực tiếp bị cơ sở dữ liệu từ chối.

`DatVeDongThoiTest`
- `banDungSoGheDuocPhep_khongBanVuot`: 30 request cùng lúc vào suất 10 ghế, đúng 10 request 201 và 20 request 409, ghế về 0, mọi vé CONFIRMED đều có payment_ref.
- `haiSuatChieuCungLuc_khongSuatNaoBanVuot`: request đồng thời vào hai suất (5 ghế và 7 ghế), mỗi suất bán đúng số ghế của nó, tổng vé khớp số ghế đã trừ.
- `dongThoiLanThanhToanLoi_maTraVeVaDuLieuVanDung`: lẫn request hợp lệ và request bị cổng thanh toán từ chối, mọi request hợp lệ vẫn được 201, request lỗi trả 402 (hoặc 409 khi hết ghế), ghế ban đầu = ghế còn lại + tổng vé CONFIRMED.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Thiết kế API đặt vé để không bán vượt ghế khi nhiều người đặt cùng lúc và hoàn tác được khi thanh toán lỗi | Hai hướng: (a) một `@Transactional` giữ khoá dòng suốt lúc gọi cổng thanh toán; (b) trừ ghế bằng câu update có điều kiện trong transaction ngắn, gọi cổng thanh toán ngoài transaction, lỗi thì cộng ghế lại | Giữ (b). Hướng (a) làm các request cùng suất xếp hàng chờ khoá dòng, dễ quá `LOCK_TIMEOUT` 10 giây của H2 và giữ kết nối lâu. Bỏ cách đọc số ghế rồi trừ trong Java vì có khoảng hở giữa đọc và ghi. Kiểm chứng bằng `DatVeDongThoiTest` |
| 2 | Vì sao request hợp lệ có thể bị 409 nhầm khi lẫn request thanh toán lỗi | Request sắp bị từ chối giữ ghế tạm thời, request hợp lệ khác thấy hết ghế. Gợi ý thêm khoá `ReentrantLock` theo từng suất bọc cả chuỗi trừ ghế, thanh toán, lưu vé | Giữ, vì đề yêu cầu chỉ trả 409 khi thật sự hết ghế. Chấp nhận giới hạn: chỉ đúng khi chạy một tiến trình. Kiểm chứng bằng `dongThoiLanThanhToanLoi_maTraVeVaDuLieuVanDung` (các request hợp lệ đều phải được 201) |
| 3 | Cách huỷ vé mà hai request huỷ cùng lúc không cộng ghế hai lần | Đổi trạng thái bằng `update ... where status = 'CONFIRMED'` và chỉ cộng ghế khi số dòng cập nhật bằng 1, cả hai bước trong một transaction | Giữ. Thay cho cách đọc trạng thái trong Java rồi mới ghi. Kiểm chứng bằng `huyVeHaiLan_409_khongTraGheLanHai` |
| 4 | Viết test JUnit cho các tình huống khó và test đồng thời | Hai lớp test dùng MockMvc và `JdbcTemplate`, mỗi test tự tạo suất chiếu riêng để không phụ thuộc dữ liệu mẫu; test đồng thời dùng nhiều luồng bắt đầu cùng lúc bằng `CountDownLatch` | Giữ cấu trúc, tự đọc từng test để nắm mỗi test kiểm tra điều gì |
