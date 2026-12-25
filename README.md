# Kiwi

Trợ lý giọng nói tiếng Việt cho điện thoại Android, kèm điều khiển TV Android và lời nhắc có hình trên TV.
Một file cài `cai-dat/Kiwi.apk` dùng chung cho cả điện thoại và TV: máy nào mở thì tự hiện giao diện máy đó.

## Cài trên điện thoại

1. Tải `cai-dat/Kiwi.apk` về máy, mở app **File của bạn** của Samsung, tìm chữ `Kiwi` rồi bấm vào file. Nút **Mở** trong một số app chat có thể không chạy.
2. Máy hỏi thì bật **Cho phép từ nguồn này**. Samsung báo bị chặn: vào **Cài đặt > Bảo mật và quyền riêng tư**, tắt **Tự động chặn** (Auto Blocker), cài xong bật lại.
3. Play Protect hỏi thì chọn **Chi tiết khác > Vẫn cài đặt**.
4. Mở Kiwi, bấm **Còn … bước cài đặt**. Trang hướng dẫn trong app dẫn từng bước, xong bước nào có dấu tích vàng:
   - **Nút bên hông**: chọn Kiwi làm ứng dụng trợ lý. Sau đó vào **Cài đặt > Tính năng nâng cao > Phím Cạnh**, mục **Nhấn giữ** chọn **Trợ lý kỹ thuật số**. Từ đó muốn tắt điện thoại thì giữ Phím Cạnh cùng phím Giảm âm lượng.
   - **Giọng đọc tiếng Việt** của Google.
   - **Mã Gemini** (miễn phí, lấy ở aistudio.google.com/apikey) và **mã Groq** (dự phòng, console.groq.com/keys). Mã chỉ nằm trong điện thoại.
   - Quyền micro, danh bạ, gọi điện, tin nhắn, xem file. Bỏ qua quyền nào thì chỉ thiếu việc đó.

## Cài trên TV

Điện thoại và TV phải chung Wi-Fi.

1. Trên điện thoại: **Cài đặt > Hướng dẫn cài > TV > Bật chia sẻ file cài**. Điện thoại hiện một địa chỉ, ví dụ `192.168.1.23:8080`. Để yên trang này.
2. Trên TV: mở trình duyệt (ví dụ Cốc Cốc), gõ đúng địa chỉ đó, bấm **Tải Kiwi**.
3. TV hỏi thì cho phép trình duyệt cài ứng dụng không rõ nguồn gốc, quay lại chọn **Cài đặt**, rồi **Mở**. Để màn hình Kiwi TV mở.
4. Trên điện thoại: **Kết nối TV**, chọn TV, nhập mã 6 ký tự hiện trên TV. Nếu bước **Nối với Kiwi TV** chưa có dấu tích thì bấm thêm **Nối Kiwi TV**.
5. Vào **Hẹn giờ**, chọn hình, bấm **Chiếu thử**. Hình hiện, giọng nói lặp lại, hết 10 giây TV tự tắt là xong.

TV không có trình duyệt thì chép `Kiwi.apk` vào USB rồi mở bằng ứng dụng quản lý file trên TV.

## Cập nhật

Cài file mới đè lên file cũ, cài đặt vẫn giữ nguyên. File mới phải ký bằng đúng chìa khoá cũ, nên giữ kỹ `kiwi.keystore` và mật khẩu; mất thì phải gỡ app rồi cài lại từ đầu.

## Dựng từ mã nguồn

Cần JDK 17 trở lên và Android SDK 35.

```
./gradlew testDebugUnitTest      # kiểm tra phần lõi và vẽ màn hình TV ra app/build/tv
node app/src/test/ui.js          # kiểm tra giao diện điện thoại (cần Playwright)
./gradlew assembleRelease        # cần keystore.properties với hai dòng file=… và password=…
```

Phông chữ Be Vietnam Pro, giấy phép OFL trong `app/src/main/assets/ui/fonts/OFL.txt`.
