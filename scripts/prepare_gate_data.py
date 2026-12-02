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

# Yakın çekim örnekleri: kamera geçidin 2-3 m üstündeyken koyunlar büyük görünür. Eğitim karelerinden
# 2x ve 3x yakınlaştırılmış parçalar eklenir (etiketler kırpılır), model büyük koyunu da öğrenir.
import random
random.seed(7)
for img_path in sorted((out / "images/train").glob("icaerus*.jpg")):
    im = cv2.imread(str(img_path)); H, W = im.shape[:2]
    labs = [list(map(float, l.split()[1:])) for l in (out / "labels/train" / (img_path.stem + ".txt")).read_text().split("\n") if l.strip()]
    if not labs:
        continue
    for z in (2, 3):
        cw, ch = W // z, H // z
        x, y, _, _ = random.choice(labs)
        x0 = min(max(0, int(x * W) - cw // 2), W - cw); y0 = min(max(0, int(y * H) - ch // 2), H - ch)
        lines = []
        for cx, cy, bw, bh in labs:
            l, t, r, b = (cx - bw / 2) * W, (cy - bh / 2) * H, (cx + bw / 2) * W, (cy + bh / 2) * H
            il, it, ir, ib = max(l, x0), max(t, y0), min(r, x0 + cw), min(b, y0 + ch)
            if ir <= il or ib <= it or (ir - il) * (ib - it) < 0.5 * (r - l) * (b - t):
                continue
            lines.append(f"0 {((il + ir) / 2 - x0) / cw:.6f} {((it + ib) / 2 - y0) / ch:.6f} {(ir - il) / cw:.6f} {(ib - it) / ch:.6f}")
        name = f"{img_path.stem}_z{z}"
        cv2.imwrite(str(out / f"images/train/{name}.jpg"), im[y0:y0 + ch, x0:x0 + cw], [cv2.IMWRITE_JPEG_QUALITY, 92])
        (out / f"labels/train/{name}.txt").write_text("\n".join(lines))
        total += 1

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
