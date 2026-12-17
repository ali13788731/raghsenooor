# انتخاب نوبت، کنسرت هوشمند و حالت سوگواری

- رزرو شمارهٔ گوشی در اتاق (Seats.kt, Net.kt)، حالت‌های ۱۳ و ۱۴ (Effects.kt)، تشخیص انرژی آهنگ (Audio.kt).
- کامپایل و روی گوشی تست نشده.

# LUMORA – حالت جدید: «رقص نور نوبتی» (Relay light dance)

- گروهی ▸ حالت گروهی ▸ آخرین گزینه: **رقص نور نوبتی**.
- گوشی‌ها نوبتی نور می‌دهند (اول گوشی ۱، بعد ۲، بعد ۳ ...)، مثل موج مکزیکی ولی متنوع‌تر: جهت رفت، برگشت، رفت‌وبرگشت یا پرش تصادفی؛ گاهی دو گوشی روبه‌روی هم هم‌زمان روشن می‌شوند.
- هر ۱۶ ضرب (یک «عبارت» موسیقی) یک الگوی نوبت انتخاب می‌شود: نوبت‌های ۴ ضربی (آرام)، ۲ ضربی، ۱ ضربی (موج سریع)، تندشونده (۸،۴،۲،۱،۱)، کندشونده، ترکیبی، بیلدآپ و خیلی سریع.
- در هر نوبت یکی از این شکل‌ها اجرا می‌شود: روشن ماندن همراه ضرب، ۱ تا ۴ چشمک، موج نرم (روشن‌شدن و خاموش‌شدن)، یا استروب سریع سفید. گوشی‌ای که نوبتش تمام شده کمی نور محو باقی می‌گذارد.
- مدت ماندن نور روی هر گوشی از **تمپوی آهنگ** (و فاز ضرب واقعی) می‌آید؛ بدون آهنگ، از BPM و سرعت تنظیم‌شده.
- هیچ پیام شبکه‌ی جدیدی لازم نیست: همه‌ی گوشی‌ها از ساعت مشترک نمایش و تمپو همان برنامه را حساب می‌کنند. ترتیب گوشی‌ها = ترتیب ورود به اتاق (میزبان اول).
- فایل‌ها: Effects.kt (relay)، LumoraVM.kt، Scenes.kt، MainActivity.kt، ScreensGroup.kt، strings.xml (en/fa).
- کامپایل و روی گوشی تست نشده؛ اگر GitHub Actions خطا داد متنش را بفرست.

# LUMORA – نسخهٔ ۳ (ساختار تکی / گروهی)

> این نسخه هم در محیطی نوشته شد که Android SDK ندارد؛ **کامپایل و روی گوشی تست نشده** (فقط بررسی نحوی Kotlin انجام شد). اگر GitHub Actions خطا داد، متن خطا را بفرست.

## ساختار جدید
- بعد از لوگو، **هر بار** صفحهٔ «تکی / گروهی» با تصویر متحرک نشان داده می‌شود. نوار پایین، صفحهٔ خانه، تب موسیقی و تب مهمانی حذف شدند.
- در هر دو حالت انتخاب می‌کنی: **فقط نور / فقط موسیقی / موسیقی + نور**.
- تنظیمات از نو نوشته شد: تنظیمات کلی (ظاهر، صدا، شمارش، ایمنی)، تنظیمات تکی، تنظیمات گروهی. «توقف اضطراری» و موارد بی‌معنی حذف شد.

## اولین اجرا
- صفحهٔ انتخاب زبان (پیش‌فرض: زبان گوشی) ← معرفی ← **درخواست خودکار همهٔ مجوزها یک‌جا** (میکروفون، دوربین، اعلان، فایل‌های صوتی).
- نقطه‌های معرفی و حرکت صفحات همیشه چپ→راست هستند (در فارسی هم).

## حالت گروهی
- آهنگ میزبان از طریق Wi-Fi/هات‌اسپات به همهٔ گوشی‌ها فرستاده می‌شود و روی همه **هم‌زمان** (با ساعت هماهنگ) پخش می‌شود؛ نور هر گوشی از تحلیل همان آهنگ می‌آید. میزبان تا آماده شدن همه منتظر می‌ماند (یا «بدون انتظار شروع کن»).
- پیدا کردن گوشی‌ها: علاوه بر پخش UDP، **اسکن TCP کل شبکه** هم انجام می‌شود (وقتی روتر broadcast را می‌بندد).
- QR: ابتدا مجوز دوربین گرفته می‌شود؛ ماژول اسکنر هنگام نصب دانلود می‌شود.
- طراحی دوبارهٔ صفحات اتاق: کارت کد اتاق، آواتار اعضا، و دکمهٔ «بستن اتاق» / «خروج» واقعی (با تأیید).

## اجرا بیرون از برنامه
- سرویس پیش‌زمینه + اعلان «در حال اجرا» (با دکمهٔ توقف). نمایش، موسیقی، فلش و اتصال اتاق بعد از بیرون آمدن ادامه دارد. (میکروفون زنده بیرون از برنامه قطع می‌شود؛ محدودیت اندروید.)

## موسیقی
- تحلیل هر آهنگ **روی حافظه ذخیره می‌شود**؛ دفعهٔ بعد رقص نور فوراً آماده است (تنظیمات تکی ▸ پاک کردن).

## ظاهر
- اسلایدر (نوار کم‌وزیاد) از نو طراحی شد.
- همهٔ صفحات یک‌جا (عنوان + محتوا) با انیمیشن وارد می‌شوند؛ دیگر اول متن و بعد بقیه نمی‌آید.
- کاشی‌های کنار هم همیشه هم‌اندازه‌اند (`EqualRow`).

## 2.1
- Persian/English: wizard, dots, sliders (e.g. flash-frequency limit), progress bars and numbers/units (هرتز، ثانیه، دقیقه) follow the language direction.
- Home screen: dark halo behind the mode texts; "now running" card; the show can be minimised, notification shows what runs and can stop it.
- Show control: music / microphone / both; player (previous, next, seek, shuffle, repeat); host sends every new song to all phones and waits until all have it; admin panel while the show runs.
- Preview music/microphone stop when leaving a page or switching to "light only".
- Reset-to-default for every settings page. Contact screen (e-mail, phone, Cafe Bazaar feedback).
- Flash options are disabled on phones without a flash.
- Group: Wi-Fi/hotspot binding, gateway discovery, Persian digits in room codes. QR scanner now uses CameraX + ZXing (no Google Play services needed).
- App follows phone rotation (no restart); landscape layouts.

## 2.2 (UI pass)
- Premium page redesigned: animated free-room-time ring, Free vs Premium comparison table.
- Free room time is read from the Bazaar account when the app opens (not only when a room starts).
- "Quick start" removed; Solo / Group cards are wider.
- Effect studio lock screen redesigned.
- One shared app background (never removed by a page); dark theme: default text/icon colour fixed (was black), slider track contrast.
