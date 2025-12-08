# Hướng dẫn Sửa lỗi và Test System Messages

## Vấn đề hiện tại
Dựa vào hình ảnh:
1. ❌ Không thấy thông báo "[Tên] đã tham gia nhóm" trong chat
2. ❌ Member count hiển thị sai: "0 members"

## Nguyên nhân
Database chưa hỗ trợ `message_type = 'system'`, nên khi server cố gắng lưu system message, nó sẽ bị reject hoặc fail.

## Giải pháp: 3 Bước Đơn Giản

### Bước 1️⃣: Tắt tất cả
- Tắt Server (Ctrl+C hoặc Stop trong IDE)
- Tắt tất cả Client

### Bước 2️⃣: Khởi động lại Server

```bash
# Trong IDE: Run ServerMain.java
# Hoặc command line:
java -jar target/danbainoso-1.0.jar
```

**Quan sát console log - Bạn sẽ thấy:**

```
[INFO] Testing database connection...
[INFO] ✓ Database connection successful
[INFO] Running database migrations...
[INFO] Running migration: Adding 'system' to message_type enum...
[INFO] ✓ Migration completed: 'system' added to message_type enum
[INFO] ✓ Database migrations completed
[INFO] ✓✓✓ SERVER IS RUNNING! ✓✓✓
```

✅ Nếu thấy "Migration completed" → Database đã được cập nhật!

❌ Nếu thấy "Migration skipped: 'system' already exists" → OK, đã có rồi

⚠️ Nếu thấy lỗi → Chạy SQL thủ công (xem phía dưới)

### Bước 3️⃣: Khởi động Client và Test

#### Test 1: Add Member
1. Login vào 2 clients (2 users khác nhau)
2. User A: Vào tab Groups → Chọn 1 group
3. User A: Click "➕ Add Member" → Chọn User B → Add
4. **Kiểm tra:**
   - ✅ User A thấy: "[User B Full Name] đã tham gia nhóm" trong chat
   - ✅ User B (nếu đang ở group đó) cũng thấy notification
   - ✅ Member count tăng lên (ví dụ: từ "1 members" → "2 members")

#### Test 2: Kick/Leave Member
1. User A: Click "🗑️ Delete" next to User B's name (hoặc User B click "Leave")
2. **Kiểm tra:**
   - ✅ Thấy: "[User B Full Name] đã rời khỏi nhóm" trong chat
   - ✅ Member count giảm đi

#### Test 3: System Messages Persist
1. Close và reopen group chat window
2. **Kiểm tra:**
   - ✅ Các system messages vẫn còn trong chat history
   - ✅ Giống Messenger: system messages nằm xen kẽ với chat messages

## Kiểm tra Logs (Debug)

### Server Logs
File: `logs/chatapp.log`

**Khi add member, tìm:**
```
[INFO] ✓ User 123 added to group 456 as member
[INFO] ✓ Group 456 now has 2 members
[INFO] ✓ System message saved: true (messageId: 789)
[INFO] ✓ Sent member_added notification for user John Doe in group 456
```

**Khi remove member, tìm:**
```
[INFO] ✓ System message saved: true (messageId: 790) for user Jane Doe leaving group 456
[INFO] ✓ User 124 removed from group 456
[INFO] ✓ Group 456 now has 1 members
[INFO] ✓ Sent member_left notification for user Jane Doe in group 456
```

### Client Logs
**Khi nhận notification, tìm:**
```
[INFO] 📨 GroupController received WebSocket message type: member_added
[INFO] ➕ Handling member_added notification
[INFO] ➕ Member added notification: John Doe in group 456
[INFO] ➕ Current group matches, reloading...
```

## Nếu vẫn không hoạt động

### Giải pháp 1: Chạy SQL thủ công

```sql
-- Kết nối MySQL
mysql -u root -p

-- Chọn database
USE chatapp_db;

-- Cập nhật enum
ALTER TABLE messages 
MODIFY COLUMN message_type ENUM('text', 'image', 'file', 'video_call', 'system') DEFAULT 'text';

-- Kiểm tra
SHOW COLUMNS FROM messages LIKE 'message_type';
-- Output phải chứa: enum('text','image','file','video_call','system')

-- Restart server sau đó
```

### Giải pháp 2: Kiểm tra WebSocket connection

**Trong client logs, tìm:**
```
[INFO] ✓ WebSocket connected
```

Nếu không thấy → WebSocket không kết nối → Không nhận được notifications

**Fix:** Kiểm tra `config.properties`:
```properties
websocket.host=0.0.0.0
websocket.port=8887
```

### Giải pháp 3: Clear cache và rebuild

```bash
# Clean build
mvn clean install

# Hoặc trong IDE: Build > Rebuild Project
```

## Files đã được cập nhật

### Backend
- ✅ `Message.java`: Thêm `MessageType.SYSTEM`
- ✅ `schema.sql`: Thêm `'system'` vào enum
- ✅ `GroupServiceImpl.java`: Lưu system messages + logs chi tiết
- ✅ `DatabaseMigration.java`: **[MỚI]** Tự động migrate database
- ✅ `ServerMain.java`: Gọi migration khi start

### Frontend
- ✅ `GroupController.java`: 
  - Hiển thị system messages (gray background, centered)
  - Handle `member_added` và `member_left` notifications
  - Reload messages để hiển thị system messages từ DB
  - Logs chi tiết để debug

## Kết quả mong đợi

Sau khi sửa:
1. ✅ System messages hiển thị trong chat (giống Messenger)
2. ✅ System messages được lưu vào database (persistent)
3. ✅ Member count cập nhật đúng real-time
4. ✅ Notifications gửi đến tất cả members trong group

## Câu hỏi thường gặp

**Q: Migration có chạy mỗi lần server start không?**
A: Migration sẽ kiểm tra schema trước. Nếu `'system'` đã tồn tại, nó skip. Nếu chưa, nó sẽ thêm vào.

**Q: System messages có icon gì không?**
A: Không, chỉ là text màu xám (#65676B), background nhạt (rgba(0,0,0,0.05)), canh giữa.

**Q: Làm sao biết migration đã chạy thành công?**
A: Xem server logs khi start. Tìm dòng "✓ Migration completed" hoặc "Migration skipped".

**Q: Member count vẫn = 0 sau khi add?**
A: Kiểm tra:
1. Database đã được migrate chưa?
2. Server logs có "✓ Group X now has Y members" không?
3. Client có reload groups list không? (check `loadGroups()` được gọi)

## Liên hệ
Nếu vẫn gặp vấn đề, gửi:
1. Server logs: `logs/chatapp.log`
2. Screenshot console khi server start
3. Screenshot UI showing member count

