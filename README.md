# Sürü Defteri

İnternetsiz çalışan koyun sürüsü takip uygulaması.

## Özellikler

- **Otomatik sayım (canlı):** Telefonu geçide tut; telefonda çalışan yapay zekâ koyunları tanır, takip eder ve sarı çizgiyi geçenleri sayar. Geri dönen koyun düşülür.
- **Videodan sayım:** Çekilmiş videoyu kare kare, daha hassas modelle inceler.
- **Koyun kartları:** Küpe no, isim, cinsiyet, doğum yılı, anne, durum, notlar, fotoğraf.
- **Küpe okuma:** Kamerayı küpeye tut, numara internetsiz okunur ve kartı açılır.
- **Sayım geçmişi:** "129 / 132 · 3 eksik" gibi.
- **Otomatik güncelleme:** İnternet bulunca GitHub'dan yeni sürümü alır.

## Teknik

- Koyun tanıma: **YOLO11** (Ultralytics) + ONNX Runtime, telefonda internetsiz. Canlıda YOLO11n/s (640), videoda YOLO11s (960).
  Görüntünün tamamı değil, sayım çizgisinin çevresindeki şerit incelenir: koyunlar modelde 2-3 kat büyük görünür.
- Modeller derlemede `scripts/export_models.py` ile hazırlanır. `models/koyun.pt` (ve isteğe bağlı `models/koyun_hizli.pt`)
  eklenirse sürüye özel eğitilmiş model kullanılır (sınıflar: `koyun`, isteğe bağlı `kuzu`).
- Hata kontrolü: emin olunamayan anlar (yapışık geçiş, çizgide kaybolma) kaydedilir; düzeltmeler eğitim verisine eklenir.
- Veri topla: eğitim videoları Videolar/SuruDefteri klasörüne kaydedilir.
- Takip ve sayım: `count/Tracker.kt` (`LineCounter`), birim testleriyle doğrulanır.
- Küpe okuma: ML Kit metin tanıma (uygulamaya gömülü).
- Kotlin, Jetpack Compose, CameraX, Room.
