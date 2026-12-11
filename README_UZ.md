# English AI Tutor (0 dan IELTS 8.5 gacha) — v6.1 Security & Stability Release

Ushbu arxiv to'liq Android Studio / Gradle loyihasi bo'lib, **v6.1** versiyada barcha xavfsizlik va barqarorlik yaxshilanishlari amalga oshirilgan.

## v6.1 Xavfsizlik va Sifat Yangiliklari:
1. **DOM XSS va Apostrof Himoyasi:** Barcha dinamik tugmalar (`Tap-to-Translate`, `IELTS Reading`, `Idioms & Phrasal Verbs`, `Anki Flashcards`) xavfsiz `data-*` atributlari va markazlashtirilgan event delegation tizimiga o'tkazildi.
2. **Xavfsiz API Ulanishi:** Google Gemini API kaliti URL manzilida emas, balki shifrlangan HTTP sarlavha (`x-goog-api-key`) orqali uzatiladi.
3. **Android WebView va Fayl Xavfsizligi:** `allowBackup="false"`, `allowFileAccess="false"`, tashqi URL himoyasi, `saveFile` uchun Path Traversal filtri hamda `onPause()` / `onResume()` lifecycle boshqaruvi qo'shildi.
4. **Qat'iy Backup Validatsiyasi:** `.json` zaxira fayllarni tiklashda barcha maydonlar va hajm cheklovlari avtomatik tekshiriladi.

## Tayyor `.apk` faylni olish (2 daqiqada, Android Studio'siz):
1. [github.com](https://github.com) saytida yangi repository yarating va ushbu arxiv ichidagi barcha fayllarni yuklang.
2. **Actions** bo'limiga o'ting va **Build EnglishTutor v6.1 APK → Run workflow** ni bosing.
3. 2 daqiqadan so'ng tayyor **EnglishTutor-v6.1-APK** faylini yuklab oling va telefoningizga o'rnating!
