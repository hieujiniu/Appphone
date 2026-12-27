# Kiwi

Trợ lý giọng nói tiếng Việt cho điện thoại Android, kèm điều khiển TV Samsung, TV Android và lời nhắc có hình trên TV.
Một file cài `cai-dat/Kiwi.apk` dùng chung cho cả điện thoại và TV Android: máy nào mở thì tự hiện giao diện máy đó.

## Cài trên điện thoại

1. Tải `cai-dat/Kiwi.apk` về máy, mở app **File của bạn** của Samsung, tìm chữ `Kiwi` rồi bấm vào file. Nút **Mở** trong một số app chat có thể không chạy.
2. Máy hỏi thì bật **Cho phép từ nguồn này**. Samsung báo bị chặn: vào **Cài đặt > Bảo mật và quyền riêng tư**, tắt **Tự động chặn** (Auto Blocker), cài xong bật lại.
3. Play Protect hỏi thì chọn **Chi tiết khác > Vẫn cài đặt**.
4. Mở Kiwi, bấm **Còn … bước cài đặt**. Trang hướng dẫn trong app dẫn từng bước, xong bước nào có dấu tích vàng:
   - **Nút bên hông**: chọn Kiwi làm ứng dụng trợ lý. Sau đó vào **Cài đặt > Tính năng nâng cao > Phím Cạnh**, mục **Nhấn giữ** chọn **Trợ lý kỹ thuật số**. Từ đó muốn tắt điện thoại thì giữ Phím Cạnh cùng phím Giảm âm lượng.
   - **Giọng đọc tiếng Việt** của Google.
   - **Mã Gemini** (miễn phí, lấy ở aistudio.google.com/apikey) và **mã Groq** (dự phòng, console.groq.com/keys). Mã chỉ nằm trong điện thoại.
   - Quyền micro, danh bạ, gọi điện, tin nhắn, xem file. Bỏ qua quyền nào thì chỉ thiếu việc đó.

## Nói mà Kiwi không nghe

Bấm nút bên hông hoặc nút mic trước, đợi màn hình hiện **đang nghe** rồi nói, nói xong ngừng chừng một giây hoặc bấm **Xong**. Kiwi không tự bật khi gọi tên.

Có mã Gemini hoặc Groq thì Kiwi tự thu câu nói rồi gửi lên đó để chép ra chữ, không cần ứng dụng Google. Tắt mục **Tự nghe bằng AI** trong Cài đặt của Kiwi thì quay về máy nghe của Google, lúc đó ứng dụng **Google** cũng phải có quyền Micro.

Kiwi báo điện thoại đang chặn micro thì vào Cài đặt của điện thoại > Ứng dụng > Kiwi > Quyền > Micro, và kéo thanh trên cùng xuống xem nút **Truy cập micro** có đang tắt không.

## TV Samsung (đời 2016 trở lên)

Không cài gì trên TV, và cũng không cài được: TV Samsung không chạy file `.apk`.

1. Bật TV, cho điện thoại và TV chung Wi-Fi.
2. Trên điện thoại: **TV > Tìm TV**, bấm tên TV.
3. TV hiện bảng hỏi thì dùng điều khiển của TV chọn **Cho phép**.

Trang **TV** có ba kiểu điều khiển: **Nút bấm**, **Vuốt** (vuốt để di chuyển, chạm để chọn, dùng được mọi nơi) và **Chuột** (rê ngón tay, hoặc giữ nút rồi rê điện thoại). Samsung chỉ cho chuột hiện ở trình duyệt web và vài ứng dụng.

Tìm bài: nói "mở Lạc Trôi trên TV" hoặc gõ trong **Tìm YouTube**, TV mở danh sách bài. TV chỉ mở YouTube mà không ra danh sách thì bật **Gõ hộ trên TV** ở trang đó. YouTube hiện trong khung Multi View thì trên TV tắt **Autorun Multi View Casting** (Cài đặt, Cài đặt chung và Quyền riêng tư, Tùy chọn màn hình bắt đầu).

Tắt TV bằng giọng nói, bằng nút **Tắt hẳn TV** hay bằng hẹn giờ đều là tắt hẳn. TV khung tranh (The Frame) thì Kiwi giữ nút nguồn chừng bốn giây, để TV không dừng ở màn hình tranh. Muốn bật TV từ điện thoại thì trên TV bật **Bật nguồn bằng di động** (Power On with Mobile).

**Hẹn giờ hiện hình rồi tắt TV:** vào **Hẹn giờ**, chọn hình, bấm **Chiếu thử**. Lần đầu TV có thể hỏi, dùng điều khiển của TV chọn **Cho phép**. Hình hiện, giọng nói lặp lại, hết giờ TV tự tắt là xong, sau đó đặt giờ.

- Điện thoại giữ giờ, nên tới giờ điện thoại phải còn pin, ở nhà và chung Wi-Fi với TV. Máy đang khoá vẫn chạy. Nên vào Cài đặt điện thoại, Ứng dụng, Kiwi, Pin, chọn Không hạn chế (Unrestricted) để máy không cho Kiwi ngủ.
- TV đang tắt thì bỏ qua lần đó. Kiwi ghi kết quả lần trước ngay dưới lời hẹn.
- Hình hiện chậm hơn giờ hẹn vài giây vì điện thoại phải dựng video trước.

Tìm không ra: xem địa chỉ IP của TV trong phần Mạng, ba số đầu phải giống của điện thoại. TV không hiện bảng hỏi: vào Quản lý thiết bị ngoài > Quản lý kết nối thiết bị trên TV, cho phép Kiwi.

## Cài trên TV Android

Dành cho TV Xiaomi, Sony, TCL... Điện thoại và TV phải chung Wi-Fi.

1. Trên điện thoại: **Cài đặt > Hướng dẫn cài > TV Android > Bật chia sẻ file cài**. Điện thoại hiện một địa chỉ, ví dụ `192.168.1.23:8080`. Để yên trang này.
2. Trên TV: mở trình duyệt (ví dụ Cốc Cốc), gõ đúng địa chỉ đó, bấm **Tải Kiwi**.
3. TV hỏi thì cho phép trình duyệt cài ứng dụng không rõ nguồn gốc, quay lại chọn **Cài đặt**, rồi **Mở**. Để màn hình Kiwi TV mở.
4. Trên điện thoại: **Kết nối TV**, chọn TV, nhập mã 6 ký tự hiện trên TV. Nếu bước **Nối với Kiwi TV** chưa có dấu tích thì bấm thêm **Nối Kiwi TV**.
5. Vào **Hẹn giờ**, chọn hình, bấm **Chiếu thử**. Hình hiện, giọng nói lặp lại, hết 10 giây TV tự tắt là xong.

TV không có trình duyệt thì chép `Kiwi.apk` vào USB rồi mở bằng ứng dụng quản lý file trên TV.

## Cập nhật mà không phải điền lại mã

1. Tải file `Kiwi.apk` mới về, mở app **File của bạn**, bấm vào file như lần đầu. **Đừng gỡ Kiwi cũ.**
2. Máy hỏi thì bấm **Cập nhật**. Samsung báo bị chặn thì tắt **Tự động chặn** như lúc cài, xong bật lại.
3. Mở Kiwi, vào **Cài đặt**, kéo xuống cuối để xem số bản. Mã, hình, lời nhắc và TV đã nối vẫn còn nguyên.

Gỡ app thì mã mới mất. Máy không cho cài đè thì đừng gỡ vội, vì gỡ là phải điền lại từ đầu.

Người làm file: bản mới phải ký bằng đúng chìa khoá cũ và tăng `versionCode`, nên giữ kỹ `kiwi.keystore` và mật khẩu.

## Mở ứng dụng khi máy đang khoá

Android không cho app nào mở ứng dụng khác khi máy còn khoá, trừ máy ảnh. Kiwi hiện khung mở khoá ngay khi nhận lệnh, nhìn vào máy hoặc chạm vân tay là ứng dụng mở liền.

Hỏi đáp, gọi điện, nhắn SMS và điều khiển TV thì không cần mở khoá, nên ai cầm máy cũng gọi, nhắn được. Không muốn vậy thì tắt **Dùng khi khoá màn hình** trong Cài đặt của Kiwi. Gọi và nhắn Zalo vẫn phải mở khoá.

## Zalo

- **Gọi:** "gọi Zalo cho Lan". Kiwi bấm giúp dòng **Gọi điện Zalo** mà Zalo thêm vào danh bạ máy, nên Zalo cần quyền Danh bạ. Ai chưa có dòng đó thì Kiwi mở khung chat để tự bấm gọi.
- **Nhắn:** "nhắn Zalo cho Lan là mai họp lúc 9 giờ". Kiwi mở đúng khung chat và chép sẵn lời nhắn, còn dán và bấm gửi thì phải tự làm vì Zalo không cho app khác gửi thay.

- Khỏi phải vuốt sau khi nhận ra khuôn mặt: **Cài đặt > Bảo mật và quyền riêng tư**, phần khuôn mặt và vân tay, tắt **Ở lại màn hình khóa cho đến khi vuốt**.
- Khỏi mở khoá khi ở nhà: **Cài đặt > Màn hình khoá > Extend Unlock**, thêm địa điểm nhà. Lúc đó ai cầm máy ở nhà cũng mở được.

Tên mục có thể khác chút tuỳ bản Samsung.

## Giọng nói

**Cài đặt > Giọng của Kiwi**: bấm giọng nào là chọn và nghe thử giọng đó. Giọng trẻ lấy từ Google qua mã Gemini nên cần mạng, và câu Kiwi nói được gửi lên Google. Mất mạng thì Kiwi tự dùng giọng trong máy.

## Dựng từ mã nguồn

Cần JDK 17 trở lên và Android SDK 35.

```
./gradlew testDebugUnitTest      # kiểm tra phần lõi và vẽ màn hình TV ra app/build/tv
node app/src/test/ui.js          # kiểm tra giao diện điện thoại (cần Playwright)
./gradlew assembleRelease        # cần keystore.properties với hai dòng file=… và password=…
```

Phông chữ Be Vietnam Pro, giấy phép OFL trong `app/src/main/assets/ui/fonts/OFL.txt`.
