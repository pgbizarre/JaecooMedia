# JaecooMedia — TV / M3U + SmartTube YouTube + Popup ลอย สำหรับจอรถ Jaecoo J5

## ฟีเจอร์หลัก (v2.0.0)
1. **แถบเมนูด้านบน + ปุ่มอัปเดตมุมขวาบน**
   - แท็บหลัก **TV / M3U** และ **YouTube** พร้อมไอคอนอัปเดต (`OTA`) มุมขวาบน พ้นแถบแอร์ด้านล่างของจอ Jaecoo J5
2. **แท็บ TV / M3U แบบแยก Profile**
   - บันทึกแต่ละลิงก์ `.m3u` / `.m3u8` หรือไฟล์ `.m3u` เป็นโปรไฟล์แยกกัน
   - กดเข้าดูแต่ละโปรไฟล์, แก้ไขชื่อ/ลิงก์, รีเฟรชช่อง, หรือลบโปรไฟล์ได้ทันที
   - ปุ่ม **เปิดไฟล์ .m3u** สแกนไฟล์ในโฟลเดอร์ `Download` / `Documents` / `LocalSend` โดยตรง พร้อมตัวเลือกไฟล์ระบบแบบป้องกันแอปเด้ง
3. **แท็บ YouTube สไตล์ SmartTube (ไม่มีโฆษณา)**
   - ดึงหน้าฟีดผ่าน YouTube TV InnerTube (`TVHTML5`) แยกหมวดหมู่: **หน้าแรก / เพลง / ข่าว / เกม / ไลฟ์สด / ติดตาม / ประวัติ**
   - รองรับ **ล็อกอินบัญชี Google ด้วยรหัส TV Device Code** (ยืนยันผ่านมือถือที่ `google.com/device` ไม่ต้องพิมพ์รหัสผ่านบนจอรถ)
   - การ์ดภาพใหญ่เต็มตา (Grid 2 คอลัมน์บนจอกว้าง / การ์ดใหญ่บนจอแนวตั้ง)
   - ปุ่มควบคุมคลิปใหญ่กดง่าย: **ถอย/ข้าม 10 วินาที (`-10s` / `+10s`), ความเร็ว (`0.75x–2.0x`), ความละเอียด (1080p–360p), เต็มจอ, และ Popup ลอย**
4. **ปุ่ม Popup ลอยทั้ง M3U และ YouTube**
   - ลาก 1 นิ้วเพื่อย้ายตำแหน่ง และ **จีบ/ถ่าง 2 นิ้ว (Pinch-to-Zoom)** บนหน้าต่างเพื่อย่อ/ขยายขนาดได้ทันที
   - ใช้ตัวเล่น `Media3 ExoPlayer` ตัวเดียวทั้งแอป สลับช่องหรือปิดหน้าต่างแล้วไม่เกิดเสียงซ้อน
5. **อัปเดตเวอร์ชันใหม่ในตัวแอป (OTA)**
   - ตั้งค่าลิงก์ GitHub Releases (`https://github.com/pgbizarre/JaecooMedia`) เพื่อโหลดและติดตั้งทับได้จากบนจอรถทันที

## วิธีสร้างไฟล์ `.apk` บน Mac
```bash
export JAVA_HOME=/Users/pong/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home
sh gradlew --project-cache-dir /tmp/jaecoo-project-cache assembleRelease --no-daemon
```
ไฟล์ APK ที่สร้างเสร็จจะอยู่ที่ `apk/JaecooMedia-v<versionName>.apk` (เช่น `apk/JaecooMedia-v2.0.0.apk`)
