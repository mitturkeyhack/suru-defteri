"""
Sürüye özel modeli eğitir ve models/koyun.pt olarak kaydeder (sonraki APK derlemesi bunu kullanır).

Kullanım:
  python scripts/train.py --data dataset/data.yaml [--epochs 60] [--base yolo11s-seg.pt]

Hazır YOLO11s-seg'den başlar (ince ayar), böylece az veriyle de iyi sonuç verir.
"""
import argparse, shutil
from pathlib import Path
from ultralytics import YOLO

ap = argparse.ArgumentParser()
ap.add_argument("--data", required=True)
ap.add_argument("--epochs", type=int, default=60)
ap.add_argument("--base", default="yolo11s-seg.pt")
ap.add_argument("--imgsz", type=int, default=640)
a = ap.parse_args()

model = YOLO(a.base)
res = model.train(data=a.data, epochs=a.epochs, imgsz=a.imgsz, batch=8, patience=20,
                  degrees=5, fliplr=0.5, mosaic=1.0, close_mosaic=10, project="egitim", name="koyun", exist_ok=True)
best = Path(res.save_dir) / "weights" / "best.pt"
dst = Path(__file__).resolve().parent.parent / "models" / "koyun.pt"
shutil.copy(best, dst)
m = YOLO(str(best)).val(data=a.data)
print(f"Kaydedildi: {dst}  ·  maske mAP50: {m.seg.map50:.3f}  kutu mAP50: {m.box.map50:.3f}")
