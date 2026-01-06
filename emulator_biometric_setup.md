# Android Emülatör Biyometrik Kurulum Rehberi

## Yöntem 1: Extended Controls (En Kolay)

1. **Emülatörü çalıştırın**
2. **Sağ taraftaki "..." (Extended Controls) butonuna tıklayın**
3. **"Fingerprint" sekmesine gidin**
4. **"Add Fingerprint" butonuna tıklayın**
5. **Parmak izi adı verin** (örn: "Test Fingerprint")
6. **"Touch sensor" butonuna tıklayın** (kayıt işlemi için)
7. **İşlem tamamlandığında "Fingerprint added" mesajı görünecek**

## Yöntem 2: Settings Üzerinden

1. Emülatörde **Settings** uygulamasını açın
2. **Security** → **Fingerprint** (veya **Biometrics & security**)
3. **Add fingerprint** seçeneğine tıklayın
4. Adımları takip edin

## Yöntem 3: ADB Komutu (Hızlı Test)

Terminal/Command Prompt'ta şu komutu çalıştırın:

```bash
adb -e emu finger touch 1
```

Bu komut emülatörde parmak izi dokunuşunu simüle eder.

## Face ID için (Android 10+)

1. Extended Controls → **Virtual sensors** → **Face**
2. Veya Settings → **Security** → **Face unlock**

## Test Etme

Biyometrik ekledikten sonra:
1. Uygulamanızı açın
2. "UNLOCK (Biometric)" butonuna tıklayın
3. Biyometrik doğrulama penceresi açılmalı
4. Extended Controls'dan "Touch sensor" ile doğrulayın

## Sorun Giderme

### Biyometrik görünmüyorsa:
- Emülatör API seviyesini kontrol edin (API 28+ önerilir)
- Emülatörü yeniden başlatın
- Settings → Security'de biyometrik seçeneklerini kontrol edin

### "No biometric enrolled" hatası:
- Extended Controls'dan biyometrik eklediğinizden emin olun
- Settings'te biyometrik kaydının olduğunu kontrol edin

