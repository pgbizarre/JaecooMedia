# JaecooStudio & JaecooMedia Web Portal

เว็บพอร์ทัลสำหรับ:
1. **ดาวน์โหลดตัวติดตั้ง (`index.html`)** — ตรวจจับ OS อัตโนมัติ (macOS / Windows / Android) พร้อมเวอร์ชันล่าสุดและขนาดไฟล์
2. **คู่มือสอนใช้งาน (`how-to.html`)** — แยกขั้นตอนตามอุปกรณ์ + วิธีสำรองข้อมูลก่อนเข้าศูนย์ + FAQ
3. **หลังบ้านจัดการเว็บ (`j5-admin-control.html`)** — แก้ไขข้อความหน้าเว็บ, เพิ่ม/ลบ/เรียงขั้นตอน How-To, อัปโหลดรูปประกอบ และอัปโหลด/สลับไฟล์ติดตั้งได้ทันที

---

## วิธีทดสอบเปิดใช้งานบนเครื่อง Mac ทันที (ไม่ต้องลง Node.js)

```bash
/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home/bin/java web/local-server.java
```

จากนั้นเปิดเบราว์เซอร์ไปที่:
- หน้าดาวน์โหลด: http://127.0.0.1:8787/
- หน้า How-To: http://127.0.0.1:8787/how-to.html
- หน้า Admin: http://127.0.0.1:8787/j5-admin-control.html

---

## วิธีนำขึ้นออนไลน์ฟรี (Cloudflare Pages + R2 + KV)

1. **สร้างที่เก็บไฟล์ใหญ่ (Cloudflare R2)**:
   - เข้า Cloudflare Dashboard > R2 > Create bucket ชื่อ `jaecoo-installers`
2. **สร้างที่เก็บข้อความและรายการเวอร์ชัน (Cloudflare KV)**:
   - เข้า Workers & Pages > KV > Create namespace ชื่อ `JAECOO_KV`
3. **Deploy ตัวเว็บ (`web/`)**:
   - เข้า Workers & Pages > Create > Pages > Connect to Git (หรือ Direct Upload โฟลเดอร์ `web`)
   - ตั้งค่า **Root directory** เป็น `web` และ **Build command** เว้นว่างไว้
4. **ผูก Bindings ใน Pages Settings > Functions**:
   - KV namespace binding: `JAECOO_KV`
   - R2 bucket binding: `JAECOO_R2` -> `jaecoo-installers`
5. **ตั้งรหัสผ่าน Admin**:
   - Pages Settings > Environment variables > เพิ่ม `ADMIN_TOKEN` (เช่นรหัสผ่านที่คุณตั้งเอง)
6. **เปิดหน้า `/j5-admin-control` เพื่ออัปโหลดไฟล์ `.dmg` / `.exe` / `.apk` และตั้งเป็นตัวหลัก** (รองรับไฟล์ใหญ่เกิน 100MB ด้วย Multipart Chunk Upload อัตโนมัติ)
