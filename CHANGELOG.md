# EasyScan changelog

## Unreleased

- EasyScan uses the same light and dark color palettes as SharpScan, with optional wallpaper colors. Settings opens as a full screen with standard preference controls, and the AutoShot Delay row shows its current duration. About EasyScan is in the Settings menu.

- AutoShot Delay appears after Languages in Settings for builds with the updated camera SDK. Automatic capture waits one second by default after the document is ready. The saved delay applies from the page list and page viewer.

- Changing the color profile or Strong Shadows keeps saved OCR and edits. The OCR editor shows a notice when the image settings differ and replaces saved text only when an explicit new read finds usable text. The editor preview shows the cropped original at the saved rotation.

- Keep the finished preview and its zoom and position visible while a border edit is applied. The new crop replaces it when ready, with a small progress message for longer updates.

- Keep the font needed for visible PDF footers in release assets and move additional OCR fonts to debug assets. Extract the full set only for the debug text overlay. Qualification against the published SDK remains required before release.
