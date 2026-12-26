# MuseLEHA 1.9.10 — UI tokens (single scale)

One Menu-density token set for every Android screen. Ha's 25/12
screenshot correction: other pages must be compact LIKE the Menu
sheet — the Menu must not be enlarged to match the other pages.
The old `Ui.compactMenu` two-scale system stays deleted; now the
single scale itself is the compact Menu density, applied to Menu,
Team, Status, account settings/management, Schedule, Add job,
Downloads, Log, Settings, Library, Vault and About (Android +
Desktop equivalents). Shared constants live in
`android/java/com/leha/museleha/Ui.java` and are mirrored in
`tools/design-tokens/tokens.json`.

## Token table

| Token (Ui.java) | Android | Desktop equivalent | Used for |
|---|---|---|---|
| `SPACING_DP` | 4dp | 4px | spacing unit, all gaps are multiples |
| `PAGE_MARGIN_DP` | 12dp | 12px | page/card/empty-state side margin |
| `HEADER_HEIGHT_DP` | 48dp | 48px | top bar min height |
| `PAGE_TITLE_SP` | 16sp | 16px | page/sheet title, About name |
| `SECTION_SP` | 10.5sp | 11px | uppercase section/group title, header sub |
| `SETTING_ROW_MIN_DP` | 44dp | 44px | setting/menu row min height |
| `ICON_BOX_DP` | 30dp | 30px | leading icon tile / header avatar |
| `ICON_GLYPH_DP` | 17dp | 17px | icon glyph inside the box |
| `ROW_TEXT_SP` | 13.5sp | 13px | row title, button label, input text |
| `SECONDARY_SP` | 11.5sp | 11px | row sublabel, status pill, meta |
| `INPUT_HEIGHT_DP` | 44dp | 44px | text input min height |
| `PRIMARY_BUTTON_HEIGHT_DP` | 44dp | 44px | primary/sheet action buttons |
| `FIELD_LABEL_SP` | 12sp | 12px | label above a form field, pill label |
| `TOUCH_MIN_DP` / `RADIO_TOUCH_MIN_DP` | 44dp | 44px | radio/checkbox/pill/icon-button/segmented min touch |
| `RADIUS_CARD` | 16dp | 16px | grouped card, empty state, sheet top |
| `RADIUS_BUTTON` / `RADIUS_INPUT` | 12dp | 12px | buttons, inputs, member chips |
| `RADIUS_ICON` | 10dp | 10px | icon tile corner |

Desktop CSS variables in `desktop/app/styles.css` carry the same
values (px); both platforms changed together in this pass.

## Colours (existing palette, unchanged)

| Role | Light | Dark |
|---|---|---|
| bg | `#F5F6FA` | `#0F1117` |
| surface | `#FFFFFF` | `#171B24` |
| accent | `#0E7C86` | `#2BB3BE` |
| text | `#141A24` | `#F2F5FA` |
| muted | `#66707E` | `#9AA7B8` |
| divider | `#E8EAF1` | `#262D3B` |

Theme variants (Mono/Warm/Midnight) keep resolving in `Ui` colour
methods. Switch: ON = accent track + white thumb; OFF = mid-grey track
(`#8A94A6` light / `#55606E` dark) + light thumb, 44dp touch height,
content description "Đang bật"/"Đang tắt".

## Shared helpers (Ui.java)

- `groupedCard(ctx)` / `card(ctx)` — one surface, radius 16, 12dp
  margins; rows inside are transparent.
- `divider(ctx)` — hairline inset past the icon box;
  `dividerInset(ctx, leftDp)` for icon-less rows.
- `row(...)` — min 44dp, 30dp icon box, 13.5sp title, 11.5sp sub.
- `groupTitle(...)` — 10.5sp section title at the 12dp margin.
- `fieldLabel(ctx, text)` — 12sp label above a field.
- `pageTitle(...)`, `secondaryLabel(...)`, `toggle(...)`,
  `styleInput(...)` (44dp, radius 12), `emptyState(...)` (12dp side
  margins, never edge-to-edge), `logo(ctx, sizeDp)` — contain
  (`FIT_CENTER`) + ~14% inset padding, never crop/cover.

## Screens changed in this pass

- `Ui.java` — tokens above, compact scale removed, grouped cards with
  dividers, switch contrast, sheet/header/row/input/pill sizes.
- `MainActivity.java` — header 48dp/16sp; Settings grouped cards;
  About redo (large padded logo, name "MuseLEHA", description, four
  features, one info frame: Phiên bản 1.9.10, Ngày phát hành
  26/12/2026, Phát triển bởi Le Ha, Copyright © 2026 Le Ha, Apache
  License 2.0; GitHub + Kiểm tra cập nhật open the releases page via
  `ACTION_VIEW`; compact Đóng; single "Giới thiệu" title in the shell,
  no duplicate sheet title); version label 1.9.6 → 1.9.10;
  "Vân tay/khuôn mặt"; backup/restore field labels.
- `AccountSettingsActivity.java` — header/avatar/title tokens, grouped
  cards with dividers (incl. clone/file-type sheets), job rows inside
  the grouped card, field labels in rename/note/job forms, radio and
  checkbox touch ≥44dp, date/time/add buttons 44dp,
  "Thêm file/ảnh", log/empty-state margins.
- `TeamActivity.java` — presentation only: header/tabs tokens, compact
  stepper "Làm → Kiểm chéo → Chốt final", member chips (avatar + name
  + Chủ đội/Thành viên + status dot + "Đang mở"/"Chưa mở"), segmented
  "Tất cả"/"Trao đổi chung" one row at 44dp, compose card (Gửi tới /
  Tự chuyển tiếp / input / one primary "Gửi cho đội"), placeholder
  "Nhắn chung cho cả đội/giao việc…", empty workflow card with 12dp
  margin, compact primary/secondary actions (44dp), duplicate template button removed when no workflow exists,
  "Đính kèm file/ảnh", field labels in the edit form.
- Logo — Android adaptive icon foreground inset 20% per side
  (`ic_launcher_foreground.xml` inset drawable over the unchanged
  mark); Desktop `logo.png`/`icon.png` padded to ~14% transparent per
  side (512×512 RGBA, content bbox 71,71–440,440); `icon.ico`
  regenerated at 16/24/32/48/64/128/256 with the same padding.

## Account strip / rail badges (1.9.10)

- Additional/infinite token badge FIRST (leftmost, violet
  `#7C3AED`), weekly badge second (level colour). BOTH slots are
  ALWAYS visible on the strip/rail, in Status rows and in the
  Menu Token item (supplementary first): unknown supplementary
  shows a `--` placeholder, never hidden and never a fake 0%;
  unlimited with no percent shows ∞. A 0% weekly account with
  additional tokens left shows both, infinite first.
- Off accounts are hidden from strip/rail and shown dimmed with
  an "Off" pill in account management/settings (tap = On, login
  preserved).
- Screens also changed: Menu (2-col, 44dp cells, scrolls),
  Account settings panel (Off toggle group), Schedule empty +
  Add job, Dashboard account rows (Off state), About (Android +
  Desktop), Team Muse (Android + Desktop).
