"""
Kapı modelini eğitir: koyunları kuşbakışı (tepeden) tanır. models/kapi.pt olarak kaydeder.
Hazır modeller tepeden bakan koyunu tanımaz (kayak, muz sanar); bu model bunun için gerekir.

Kullanım: python scripts/train_gate.py --data gate_ds/data.yaml --epochs 60
"""
import argparse, shutil
from pathlib import Path
from ultralytics import YOLO

ap = argparse.ArgumentParser()
ap.add_argument("--data", required=True)
ap.add_argument("--epochs", type=int, default=60)
ap.add_argument("--base", default="yolo11n.pt")
a = ap.parse_args()

res = YOLO(a.base).train(
    data=a.data, epochs=a.epochs, imgsz=640, batch=16, patience=15, device="cpu",
    degrees=180, flipud=0.5, fliplr=0.5, scale=0.8, mosaic=1.0, close_mosaic=10, hsv_s=0.7, hsv_v=0.5,
    project="egitim", name="kapi", exist_ok=True, plots=False,
)
best = Path(res.save_dir) / "weights" / "best.pt"
dst = Path(__file__).resolve().parent.parent / "models" / "kapi.pt"
shutil.copy(best, dst)
m = YOLO(str(best)).val(data=a.data, device="cpu", plots=False)
print(f"KAYDEDILDI {dst}  mAP50={m.box.map50:.3f}  mAP50-95={m.box.map:.3f}")
