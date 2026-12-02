"""
Kapı (kuşbakışı) modeli için eğitim verisini hazırlar.

Kaynak: ICAERUS projesi, "Drone videos and their annotations of passing sheep (for counting purpose)",
Zenodo 10.5281/zenodo.12094356, lisans CC BY 4.0 (Institut de l'Elevage). Koyunlar 5-10 m yükseklikten,
bir koridordan geçerken çekilmiş; her kare YOLO biçiminde etiketli.

Ayrıca data/kapi/ altında (images/*.jpg + labels/*.txt) senin kendi etiketli karelerin varsa onlar da eklenir.

Kullanım: python scripts/prepare_gate_data.py --out gate_ds
"""
import argparse, io, os, shutil, urllib.request, zipfile
from pathlib import Path
import cv2

URL = "https://zenodo.org/api/records/12094356/files/Sheep_video_annotations_datasets.zip/content"
FLIGHTS = {"8": "YOLO.1.1_crop_23.11.23-8", "10": "YOLO1.1_crop_23.11.23-10",
           "12": "YOLO1.1_crop_23.11.23-12", "13": "YOLO1.1_crop_23.11.23-13"}
VAL = {"12"}  # bir uçuş sınav için ayrılır: model hiç görmediği videoda ölçülür

ap = argparse.ArgumentParser()
ap.add_argument("--out", default="gate_ds")
ap.add_argument("--cache", default=".cache/icaerus")
a = ap.parse_args()

cache = Path(a.cache); cache.mkdir(parents=True, exist_ok=True)
zpath = cache / "sheep.zip"
if not zpath.exists():
    print("ICAERUS veri seti indiriliyor…")
    urllib.request.urlretrieve(URL, zpath)
root = cache / "x"
if not root.exists():
    zipfile.ZipFile(zpath).extractall(root)
base = root / "depot_zenodo_2_annotations"
for z in (base / "YOLO1.1").glob("*.zip"):
    d = cache / "yolo" / z.stem
    if not d.exists():
        zipfile.ZipFile(z).extractall(d)

out = Path(a.out)
for s in ("images/train", "images/val", "labels/train", "labels/val"):
    (out / s).mkdir(parents=True, exist_ok=True)
total = 0
for k, folder in FLIGHTS.items():
    split = "val" if k in VAL else "train"
    labels = cache / "yolo" / folder / "obj_train_data"
    cap = cv2.VideoCapture(str(base / "Videos" / f"crop_23.11.23-{k}.MP4"))
    i = 0
    while True:
        ok, f = cap.read()
        if not ok:
            break
        lab = labels / f"frame_{i:06d}.txt"
        if lab.exists():
            name = f"icaerus{k}_{i:06d}"
            cv2.imwrite(str(out / f"images/{split}/{name}.jpg"), f, [cv2.IMWRITE_JPEG_QUALITY, 92])
            shutil.copy(lab, out / f"labels/{split}/{name}.txt")
            total += 1
        i += 1

own = Path("data/kapi")
if (own / "images").exists():
    for img in (own / "images").glob("*.jpg"):
        lab = own / "labels" / (img.stem + ".txt")
        if lab.exists():
            shutil.copy(img, out / "images/train" / img.name)
            shutil.copy(lab, out / "labels/train" / lab.name)
            total += 1

(out / "data.yaml").write_text(f"path: {out.resolve()}\ntrain: images/train\nval: images/val\nnames:\n  0: sheep\n")
print(f"{total} kare hazır → {out}")
