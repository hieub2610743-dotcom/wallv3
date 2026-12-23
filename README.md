# Rift VFX Coin Wall & Dr. Strange Sparks — Fabric 1.20.1 (v2.3.0, GitHub Actions Build Ready)

Repo đã cấu hình sẵn để **đẩy thẳng lên GitHub** và tự động build file `.jar` bằng GitHub Actions (không cần `gradlew` hay `gradle-wrapper.jar`).

## Nâng cấp ở bản v2.3.0 (Tia lửa Dr. Strange)
- **Hệ thống tia lửa billboard theo vận tốc (`RiftVfxRenderer.java`):** ẩn 10 khối lập phương `spark_01..10` cũ và thay bằng vệt tia lửa kéo dài 1 draw-call (`MAX_SPARKS = 2400`), tự xoay mặt hướng về camera.
- **Không cần thêm file `.png` mới:** tự tạo dynamic texture `NativeImageBackedTexture` (32×8 px) lúc chạy cho cả 2 chế độ: sắc cạnh MC Cutout (`getEntityCutoutNoCull`) và mờ phát sáng (`getEntityTranslucentEmissive`).
- **Thông số đã áp từ Spark Lab Preview:**
  - `SPARK_GRADIENT_COLOR = true` (chuyển màu vàng hổ phách → vàng kem → xanh ngọc khớp `rift_vfx.png`)
  - `SPARK_SOFT_EMISSIVE = false` (sắc cạnh Cutout)
  - `SPARK_BURST_PER_SEG = 55` (nổ ngay tại từng đốt `rift_seg_02..15` vừa xé mở)
  - `SPARK_IDLE_RATE = 160.0f` tia/giây dọc hai mép khe nứt khi mở
  - `SPARK_LAUNCH_SPEED = 13.0f` block/giây, `SPARK_STREAK_SCALE = 0.10f` giây, `SPARK_SWIRL_SPREAD = 0.75f`
  - `SPARK_GRAVITY = 18.0f` block/giây², `SPARK_DRAG = 1.20f`, `SPARK_LIFE_SEC = 1.10f` giây
  - `SPARK_WIDTH = 0.09f` block, `SPARK_BOUNCE = 0.38f` (có tia mảnh phụ nảy khi chạm đất)
- Giữ nguyên toàn bộ `rift_vfx.geo.json`, `rift_vfx.animation.json`, `rift_vfx.png` và hệ thống bức tường xu 4 loại từ v2.2.0.

## Cách build trên GitHub
1. Giải nén file ZIP này.
2. Tạo/cập nhật repo GitHub và upload **toàn bộ nội dung bên trong thư mục vừa giải nén** (đảm bảo `.github/workflows/build.yml`, `build.gradle`, `gradle.properties`, `settings.gradle`, `src/` nằm ngay ở thư mục gốc của repo).
3. Vào tab **Actions** → chọn workflow **Build Fabric Mod** (nếu chưa tự chạy thì bấm **Run workflow**).
4. Build xong, mở lượt chạy xanh → mục **Artifacts** → tải **`riftvfx-fabric-1.20.1`**.
5. Giải nén lấy file **`riftvfx-2.3.0.jar`** (bỏ file `-sources.jar`).

## Cách cài & dùng trong Minecraft
- Cài **Minecraft Java 1.20.1** + **Fabric Loader** + **Fabric API (1.20.1)** + **GeckoLib 4 (1.20.1 Fabric)**.
- Chép `riftvfx-2.3.0.jar` vào thư mục `mods/`.
- Trong game (quyền OP / bật cheat):
  - `/riftvfx spawn` — tạo vết nứt cao 25 block, dài 20 block đổ bức tường xu & bắn tia lửa.
  - `/riftvfx spawn ~ ~ ~4` — tạo ở tọa độ chỉ định.
  - `/riftvfx close` — đóng tất cả vết nứt trong bán kính 128 block.

## Tùy chỉnh nhanh trong `src/main/java/com/example/riftvfx/client/RiftVfxRenderer.java`
- **Đổi màu tia lửa sang vàng–cam Dr. Strange toàn bộ:** đổi `SPARK_GRADIENT_COLOR = false`.
- **Chuyển sang kiểu tia mềm phát sáng:** đổi `SPARK_SOFT_EMISSIVE = true`.
- **Đặc kín tường xu gần như 100%:** tăng `WALL_SPAWN_RATE = 2100.0f`, `MAX_FALLING_COINS = 4500`, `COIN_SIZE_MIN = 0.58f`, `COIN_SIZE_MAX = 0.80f`.
- **Nhẹ cho máy yếu:** giảm `WALL_SPAWN_RATE = 1100.0f`, `MAX_FALLING_COINS = 2400`, `SPARK_BURST_PER_SEG = 35`, `SPARK_IDLE_RATE = 100.0f`.
