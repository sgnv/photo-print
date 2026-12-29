# Photo Print

Android app that lays out 1, 2 or 4 photos as polaroid cards on a 4×6 inch sheet and saves a print-ready JPEG (600 dpi).

- **Layouts:** 1, 2 or 4 photos, portrait or landscape cards. Each new photo's card matches its shape; change it per photo, or for all on the main screen. On a mixed sheet the landscape cards are printed sideways, at full size.
- **Choosing photos:** the first time, choose the app to pick from (gallery apps, Google Photos, Files...). It is remembered; change it in Settings (gear, top right).
- **Editing:** tap a photo, its date or its text on the sheet to edit that. *Clear all* empties the sheet.
- **Each photo:** pinch to crop, rotate, `.cube` filter with strength, date, caption in the white border below the photo.
- **Border:** per photo or for all. *Text* has room for a caption below the photo, *Even* has the same white border on all sides, *None* fills the card with the photo. Text and ink date only print with the *Text* border; the others hide them without deleting them. New photos use the border chosen last.
- **Filters:** import a `.cube` file, or a `.zip` of them. Search by name, and apply one filter to all photos. Other LUT formats are skipped and reported.
- **Fonts:** eight bundled fonts with Thai and Latin; import your own TTF/OTF.
- **Date styles:** off, orange film date on the photo (`'26 12 23`), or black ink stamp below its bottom right corner (`15 OCT 2025`). Both print at real-life size (film digits 3 mm high, ink stamp 20 mm wide), smaller on 4-photo sheets. Set per photo or apply to all; new photos use the style chosen last.
- **Date:** the camera's date taken, else the file's modified date, else today. Android does not reliably expose a file's creation date.
- **Export:** saved to `Pictures/PhotoPrint`, with dotted cutting guides between the cards if there is more than one, then Share or Print.

Needs Android 10 or newer. Uses no internet or storage permission.

## Build

Needs Android SDK 37 and JDK 17 or newer. In PowerShell, using the Java that ships with Android Studio:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat :app:assembleRelease
```

This is the optimised build; the debug build applies filters much more slowly. It is signed with this PC's debug key, so keep building on the same PC to update an installed copy. The app is written to `app/build/outputs/apk/release/app-release.apk`. Copy it to the phone and open it, or install over USB:

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r app\build\outputs\apk\release\app-release.apk
```

## Test

```powershell
.\gradlew.bat :app:testDebugUnitTest            # layout, crop, dates, LUTs, zip import
.\gradlew.bat :app:connectedDebugAndroidTest    # drawing, fonts, photo import; needs a device
```

## Adjusting the borders

Borderless printers often trim the edges. All sheet and border sizes, in inches, are in
`app/src/main/java/com/vick/photoprint/model/Templates.kt`; preview and export both follow it.

## Licences

Bundled fonts are under the SIL Open Font License, except Special Elite (ink date), which is under the Apache License 2.0; texts are in `app/src/main/assets/licenses`.
