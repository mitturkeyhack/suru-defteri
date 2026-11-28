"""
Kendi sürünün videolarından/fotoğraflarından eğitim verisi hazırlar (ön etiketleme).

Kullanım:
  python scripts/auto_label.py --src veriler/ --out dataset/ [--model yolo11x-seg.pt] [--every 0.5]

- veriler/ içindeki videolardan her --every saniyede bir kare alır, fotoğrafları doğrudan alır.
- Uygulamanın "Eğitime gönder" ile verdiği foto_*.json düzeltmeleri varsa (silinen yanlış şekiller) onları uygular.
- Büyük bir YOLO11-seg modeliyle, uygulamadaki gibi parça parça sayar ve her koyunun şeklini
  YOLO segmentasyon etiketi (çokgen) olarak yazar.
- dataset/onizleme/ altına kontrol için boyalı kareler koyar: yanlışları düzeltmek/silmek için.
"""
import argparse, json, random, sys
from pathlib import Path
import cv2, numpy as np, onnxruntime as ort

sys.path.insert(0, str(Path(__file__).parent))
from sayim_ref import count_photo  # noqa: E402

VIDEO = {".mp4", ".mov", ".3gp", ".mkv"}
IMAGE = {".jpg", ".jpeg", ".png"}


def frames(src: Path, every: float):
    for p in sorted(src.rglob("*")):
        if p.suffix.lower() in IMAGE:
            yield p.stem, cv2.imread(str(p)), p
        elif p.suffix.lower() in VIDEO:
            cap = cv2.VideoCapture(str(p))
            fps = cap.get(cv2.CAP_PROP_FPS) or 30
            step = max(1, int(round(fps * every)))
            i = 0
            while True:
                ok, f = cap.read()
                if not ok:
                    break
                if i % step == 0:
                    yield f"{p.stem}_{i:05d}", f, None
                i += 1


def app_edits(img_path):
    """Uygulamadan gelen foto_*.json: silinen şekillerin kutuları."""
    if img_path is None:
        return []
    j = img_path.with_suffix(".json")
    if not j.exists():
        return []
    d = json.loads(j.read_text())
    return [s["box"] for s in d.get("sheep", []) if s.get("removed")]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--src", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--model", default="yolo11x-seg.pt")
    ap.add_argument("--every", type=float, default=0.5)
    ap.add_argument("--val", type=float, default=0.15)
    a = ap.parse_args()

    model = Path(a.model)
    if model.suffix == ".pt":
        from ultralytics import YOLO
        model = Path(YOLO(str(model)).export(format="onnx", imgsz=640, opset=17, simplify=True, dynamic=True))
    sess = ort.InferenceSession(str(model))

    out = Path(a.out)
    for sub in ("images/train", "images/val", "labels/train", "labels/val", "onizleme"):
        (out / sub).mkdir(parents=True, exist_ok=True)
    random.seed(7)
    total = 0
    for name, img, path in frames(Path(a.src), a.every):
        if img is None:
            continue
        H, W = img.shape[:2]
        sheep, _ = count_photo(sess, img, L=2560)
        removed = app_edits(path)
        lines, over = [], img.copy()
        for d in sheep:
            b = d["box"]
            nb = [b[0] / W, b[1] / H, b[2] / W, b[3] / H]
            if any(abs(nb[0] - r[0]) + abs(nb[1] - r[1]) + abs(nb[2] - r[2]) + abs(nb[3] - r[3]) < 0.02 for r in removed):
                continue
            gx, gy, m = d["gm"]
            cs, _ = cv2.findContours(m.astype(np.uint8), cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
            if not cs:
                continue
            c = max(cs, key=cv2.contourArea).reshape(-1, 2).astype(np.float32)
            s = 2560 / max(H, W)
            c[:, 0] = (c[:, 0] + gx) * 2 / s
            c[:, 1] = (c[:, 1] + gy) * 2 / s
            if len(c) < 3:
                continue
            lines.append("0 " + " ".join(f"{x / W:.5f} {y / H:.5f}" for x, y in c))
            cv2.polylines(over, [c.astype(np.int32)], True, (60, 200, 90), 3)
        split = "val" if random.random() < a.val else "train"
        cv2.imwrite(str(out / f"images/{split}/{name}.jpg"), img)
        (out / f"labels/{split}/{name}.txt").write_text("\n".join(lines))
        cv2.putText(over, f"{len(lines)} koyun", (30, 80), cv2.FONT_HERSHEY_SIMPLEX, 2.5, (0, 0, 255), 6)
        cv2.imwrite(str(out / f"onizleme/{name}.jpg"), cv2.resize(over, (W // 2, H // 2)))
        total += 1
        print(name, len(lines))
    (out / "data.yaml").write_text(f"path: {out.resolve()}\ntrain: images/train\nval: images/val\nnames:\n  0: koyun\n")
    print(f"{total} kare hazır: {out}")


if __name__ == "__main__":
    main()
