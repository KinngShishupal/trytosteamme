# Play Store assets

Graphics for the Google Play listing. Upload each in **Play Console → Store
listing → Main store listing** (and the icon under **Store settings / App
details**).

| File | Size | Where it goes |
|---|---|---|
| `icon-512.png` | 512 × 512 | **App icon** (hi-res icon, 32-bit PNG) |
| `feature-graphic-1024x500.png` | 1024 × 500 | **Feature graphic** (banner) |
| `screenshot-1-home.png` | 1080 × 1920 | **Phone screenshots** (min 2, max 8) |
| `screenshot-2-incident.png` | 1080 × 1920 | Phone screenshots |
| `screenshot-3-backup.png` | 1080 × 1920 | Phone screenshots |

Notes:
- The screenshots are **high-fidelity mockups generated from the real UI**
  (same colours, text and layout). They are valid for a listing. Once the app is
  on a physical phone, capturing a couple of real screenshots is recommended too.
- The icon here matches the in-app launcher icon.
- Regenerate any of these from `scripts`/the asset generator if the UI changes.

Still required by Play (text, not graphics): short description, full
description, category, content rating questionnaire, data-safety form, and the
privacy-policy URL (host `PRIVACY.md` and paste its link).
