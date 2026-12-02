"""
YOLO11 modellerini uygulamaya koyulacak ONNX biçimine çevirir.

- yolo_fast.onnx : canlı sayım (hafif). models/koyun_hizli.pt yoksa YOLO11n.
- yolo_photo.onnx: fotoğraf sayımı, şekil (maske) çıkarır; videodan sayımda da kullanılır.
                   models/koyun.pt (YOLO11-seg ile eğitilmiş) yoksa YOLO11s-seg.
Hazır modeller COCO veri setiyle eğitilmiştir ve "sheep" sınıfını tanır.

- yolo_gate.onnx : kapıda sayım, koyunları TEPEDEN tanır (models/kapi.pt, scripts/train_gate.py ile eğitilir).
                   Hazır modeller tepeden bakan koyunu tanımaz; bu dosya yoksa kapıda da hızlı model kullanılır.

Çıktı: app/src/main/assets/yolo_fast.onnx, yolo_photo.onnx, (yolo_gate.onnx), yolo_meta.json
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


def classes(names: dict) -> dict:
    return {
        "sheep": [i for i, n in names.items() if n in SHEEP],
        "lamb": [i for i, n in names.items() if n in LAMB],
        "similar": [i for i, n in names.items() if n in SIMILAR],
    }


fast_w, fast_custom = pick("koyun_hizli.pt", "yolo11n.pt")
photo_w, photo_custom = pick("koyun.pt", "yolo11s-seg.pt")

# Her model kendi sınıflarını taşır: hızlı (üst düzey), fotoğraf ("photo"), kapı ("gate").
meta = classes(export(fast_w, "yolo_fast.onnx"))
meta["photo"] = classes(export(photo_w, "yolo_photo.onnx"))
meta["label"] = "YOLO11 · sürüne özel" if photo_custom else "YOLO11"

gate = ROOT / "models" / "kapi.pt"
if gate.exists():
    meta["gate"] = classes(export(str(gate), "yolo_gate.onnx"))

for k in ("photo", "gate"):
    if k in meta and not meta[k]["sheep"]:
        raise SystemExit(f"{k} modelinde koyun sınıfı yok")
if not meta["sheep"]:
    raise SystemExit("Hızlı modelde koyun sınıfı yok")
(ASSETS / "yolo_meta.json").write_text(json.dumps(meta, ensure_ascii=False))
print("meta:", meta)
