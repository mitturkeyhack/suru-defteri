"""
YOLO11 modellerini uygulamaya koyulacak ONNX biçimine çevirir.

- yolo_fast.onnx : canlı sayım (hafif). models/koyun_hizli.pt yoksa YOLO11n.
- yolo_photo.onnx: fotoğraf sayımı, şekil (maske) çıkarır; videodan sayımda da kullanılır.
                   models/koyun.pt (YOLO11-seg ile eğitilmiş) yoksa YOLO11s-seg.
Hazır modeller COCO veri setiyle eğitilmiştir ve "sheep" sınıfını tanır.

Çıktı: app/src/main/assets/yolo_fast.onnx, yolo_photo.onnx, yolo_meta.json
"""
import json
import shutil
from pathlib import Path

from ultralytics import YOLO

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app" / "src" / "main" / "assets"
ASSETS.mkdir(parents=True, exist_ok=True)

SHEEP = {"sheep", "koyun"}
LAMB = {"lamb", "kuzu"}
SIMILAR = {"cow"}


def pick(custom: str, fallback: str) -> tuple[str, bool]:
    p = ROOT / "models" / custom
    return (str(p), True) if p.exists() else (fallback, False)


def export(weights: str, out_name: str) -> dict:
    model = YOLO(weights)
    names = model.names
    path = model.export(format="onnx", imgsz=640, opset=17, simplify=True, dynamic=True)
    shutil.copy(path, ASSETS / out_name)
    print(f"{weights} -> {out_name} ({(ASSETS / out_name).stat().st_size / 1e6:.1f} MB)")
    return {int(k): v.lower() for k, v in names.items()}


fast_w, fast_custom = pick("koyun_hizli.pt", "yolo11n.pt")
photo_w, photo_custom = pick("koyun.pt", "yolo11s-seg.pt")
if fast_custom != photo_custom:
    # Biri özel biri hazır olmasın: sınıflar karışır. Özel olan varsa ikisinde de onu kullan.
    custom = fast_w if fast_custom else photo_w
    fast_w = photo_w = custom
    fast_custom = photo_custom = True

names = export(fast_w, "yolo_fast.onnx")
names2 = export(photo_w, "yolo_photo.onnx")
assert names == names2, "İki modelin sınıfları aynı olmalı"

meta = {
    "sheep": [i for i, n in names.items() if n in SHEEP],
    "lamb": [i for i, n in names.items() if n in LAMB],
    "similar": [i for i, n in names.items() if n in SIMILAR],
    "label": "YOLO11 · sürüne özel" if fast_custom else "YOLO11",
}
if not meta["sheep"]:
    raise SystemExit(f"Modelde koyun sınıfı yok: {names}")
(ASSETS / "yolo_meta.json").write_text(json.dumps(meta, ensure_ascii=False))
print("meta:", meta)
