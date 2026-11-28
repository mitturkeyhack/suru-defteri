# Sürüye özel modeller

Buraya Sürü Defteri'nin kendi koyun videolarıyla eğitilmiş YOLO11 ağırlıkları konur:

- `koyun.pt` — hassas model (YOLO11s tabanlı). Sınıflar: `koyun` (ve isteğe bağlı `kuzu`).
- `koyun_hizli.pt` — isteğe bağlı hızlı model (YOLO11n tabanlı), aynı sınıflarla.

Dosya yoksa derleme hazır YOLO11 (COCO "sheep") modellerini kullanır.
