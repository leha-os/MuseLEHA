# Font provenance (1.9.16 phone UI)

- Family: Inter, weights 300/400/500/600/700 (Ha 27/12/2026:
  "Font inter di. Chu phu thi nho nhat thoi").
- Source: Google Fonts repository, `ofl/inter/`
  (https://github.com/google/fonts/tree/main/ofl/inter),
  upstream https://github.com/rsms/inter. Variable font
  `Inter[opsz,wght].ttf` instantiated at opsz=14 for each weight
  with fontTools varLib.instancer.
- License: SIL Open Font License 1.1 — full text in
  `android/FONT-LICENSE.txt` (OFL.txt from the same source).
  Copyright 2020 The Inter Project Authors.
- Files in `android/res/font/`: `inter_light.ttf`,
  `inter_regular.ttf`, `inter_medium.ttf`, `inter_semibold.ttf`,
  `inter_bold.ttf`, family XML `inter.xml`.
- Subset with fontTools to Latin + Vietnamese: U+0000-00FF,
  U+0100-024F, U+0300-036F, U+1E00-1EFF, U+2000-206F,
  U+20A0-20BF, U+2100-214F; layout features
  kern/liga/ccmp/locl/case/tnum kept (Inter has tabular figures).
  Vietnamese diacritics verified present after subsetting.
- Replaces Be Vietnam Pro (removed from the package 27/12/2026).
- Wordmark logo option 1: "Muse" Inter Bold, "LEHA" Inter Light
  small/thin shifted down; original script-M mark + colours
  unchanged.
