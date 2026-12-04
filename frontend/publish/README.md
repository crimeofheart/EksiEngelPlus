# Eklentiyi yayınlamadan önce gerekenler
- kodların yer aldığı zip dosyası (artık elle hazırlanmıyor, aşağıya bak)
- promo: market sayfasında kullanılacak 3 farklı büyüklükte tanıtım resmi, promotion images (/promo)
- uygulama için görüntüler ve videolar (/ss)

## Sürüm çıkarma

Versiyon numarası 7 ayrı yerde tutuluyor (package.json, package-lock.json ×2, iki
manifest varyantı, üretilen manifest.json ve android/version.json); elle değiştirme,
script hepsini birden günceller ve tutarsızlık varsa çalışmayı reddeder.

```bash
# PR master'a merge edildikten sonra
git checkout master && git pull
cd frontend/app
npm run release -- patch          # veya minor / major
git push origin master --follow-tags
```

Tag push edilince `.github/workflows/release.yml` sürüm numarasını doğrulayıp bir GitHub
Release açıyor; **dosya eklemiyor**. Dosyaları yerelde `tools/build-release.sh --upload-apk`
üretiyor (`frontend/publish/dist/`: iki tarayıcı zip'i, AAB, APK ve `SHA256SUMS`). Zip'leri
Chrome Web Store ve addons.mozilla.org'a yükle — aynı Firefox zip'i hem masaüstünü hem
Firefox for Android'i karşılıyor. Play'e gönderim ayrı ve isteğe bağlı.

İmzalı APK ve AAB'yi uygulamalar paylaşımına da koy:

```bash
tools/publish-apks.sh             # /mnt/zmbshare/Download2/APKs
tools/publish-apks.sh <dizin> --dry-run
```

Araç yeniden derlemez; `SHA256SUMS` ve imza sertifikasını doğrular,
`EksiEngelPlus-<sürüm>.apk`, `EksiEngelPlus.apk` ve `EksiEngelPlus-<sürüm>.aab` yazar,
kopyaları SHA-256 ile doğrular ve yalnızca bu uygulamanın eski sürümlü dosyalarını siler.
Tarayıcı zip'leri kopyalanmaz (yalnızca mağaza yüklemesi). Testi:
`bash tools/tests/test-publish-apks.sh`.

Zip'leri yayınlamadan yerelde denemek için:

```bash
cd frontend/app && npm run package     # -> frontend/publish/dist/*.zip
```

## Chrome Web Store izin gerekçeleri

Privacy practices sekmesine girilen metinler. Yeni bir izin eklenince buraya da ekle.

- `alarms` (0.6.0'dan beri):

  > Schedules a periodic background task (every 5 minutes) that syncs the user's queued and completed block/mute operations with the extension's own server (eksiengelplus.duzgun.org), so the queue stays the same on all of the user's devices and pending work resumes after the service worker has stopped. A Manifest V3 service worker cannot keep timers between wake-ups, so chrome.alarms is the only reliable way to run it. When the user turns history sync off in the settings, the task sends nothing.

## Ayrıca
- Sürüm notlarını `frontend/app/assets/js/changelog.js` içine yaz; tek kaynak orası.
  Ardından `npm run changelog` ile `docs/changelog.json`'ı üret (`npm run check` bayat
  kalmışsa zaten hata veriyor). `docs/changelog.txt` arşiv, oraya sürüm eklenmiyor.
- Android tarafında `ReleaseNotes.kt`'yi aynı metinle güncelle; `ReleaseNotesTest`
  yayınlanan sürüm için kelimesi kelimesine eşleşme arıyor.
- welcome.html'i elle güncellemeye gerek yok: changelog.js'i kendisi okuyor.
- Site (eksiengelplus.duzgun.org) bu repodaki Django backend'i; sürüm ve notlar
  `api/release_info.py` üzerinden türetiliyor, şablon düzenlemek gerekmiyor. Host'ta
  `git pull` + `systemctl restart gunicorn-eksiengel` yeterli.
- Gerekiyorsa markettext.txt'i düzenle.
- Mağaza görselleri değiştiyse ./ss ve ./promo klasörlerini tazele.
