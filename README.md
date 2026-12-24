# 🌟 Kelime Kutusu — Çocuklar İçin Günlük İngilizce Kelime Uygulaması

Spring Boot tabanlı, hafif ve mobil öncelikli (Redmi 8 uyumlu) günlük 10 İngilizce kelime ezberleme uygulaması.

## Özellikler
- **Günlük 10 Kelime**: Her gün için en fazla 10 kelimelik çalışma seti.
- **Önceki Günler & Karışık Tekrar**: Geçmiş günlerin kelimelerini gün gün veya karışık 10 kelimelik tekrar modunda çalışabilme.
- **İki Yönlü Çalışma**: `İngilizce → Türkçe` ve `Türkçe → İngilizce` arasında tek dokunuşla geçiş.
- **İki Çalışma Modu**:
  - **Kartlar (Flashcards)**: Cevabı göster, `Bildim!` veya `Tekrar Sor` (bilinmeyenler tur sonunda tekrar gelir).
  - **Test (4 Şıklı Quiz)**: 4 şıklı çoktan seçmeli alıştırma ve yıldız puanı.
- **Seslendirme (TTS)**: Android Chrome / Web Speech API ile normal ve yavaş (`🐢 Yavaş`) telaffuz.
- **Yönetim Paneli (`/admin.html`)**: Şifre korumalı kelime ekleme, toplu ekleme (her 10 kelimeyi sonraki günlere otomatik dağıtma), düzenleme ve silme.
- **Redmi 8 Uyumlu Hafif Önyüz**: Harici ağır kütüphane olmadan hızlı açılan, büyük dokunma alanlı tasarım. "Ana Ekrana Ekle" (PWA manifest) destekli.

## Yerel Çalıştırma

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk
mvn spring-boot:run
```

Uygulama `http://localhost:8080` adresinde başlar.
- İlk açılışta veritabanı boşsa örnek olarak **3 günlük 30 kelime** otomatik eklenir.
- Veritabanı `./data/kelimeler.mv.db` dosyasında saklanır (uygulama kapansa da kelimeler kaybolmaz).
- Yönetici paneli: `http://localhost:8080/admin.html` (varsayılan şifre: `1234`).

### Aynı Wi-Fi'daki Redmi 8'den Test Etme
Bilgisayarınızın yerel IP adresini öğrenip (örn. `192.168.1.25`), Redmi 8 Chrome tarayıcısında `http://192.168.1.25:8080` adresini açabilirsiniz.

## Herkese Açık Yayınlama (Production)

Uygulama `Dockerfile` ve PostgreSQL (`prod` profili) ile Render, Railway, Fly.io veya herhangi bir sunucuda yayınlanmaya hazırdır.

Ortam değişkenleri:
- `SPRING_PROFILES_ACTIVE=prod`
- `SPRING_DATASOURCE_URL=jdbc:postgresql://HOST:5432/DB_NAME`
- `SPRING_DATASOURCE_USERNAME=...`
- `SPRING_DATASOURCE_PASSWORD=...`
- `APP_ADMIN_PASSWORD=guclu-bir-sifre`
- `PORT=8080`
