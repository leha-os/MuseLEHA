# Changelog

All notable changes to MuseLEHA are documented here. The format is
based on Keep a Changelog, and this project adheres to semantic
versioning for the Android app (`android/version.properties`).

<!-- CHANGELOG:INSERT -->

## [1.9.18] - 2026-12-27

Android (versionCode 45, cài đè) + Desktop chung số phiên bản.
Menu tổ chức lại chuẩn 1 trang 1 cột, tối đa 2 lớp, 10 mục
4 nhóm: Thường dùng (Đội Muse, Lịch gửi việc, Tải xuống) /
Tài khoản (Tất cả tài khoản, Cài đặt tài khoản này, Ngủ đông
& dữ liệu) / Trang hiện tại (thanh 3 nút) / Hệ thống (Cài đặt
chung, Sao lưu & khôi phục, Kết nối chung), Giới thiệu ở dòng
cuối. Bỏ trùng: token ở đầu Menu là trạng thái token, Thêm tài
khoản trong Tất cả tài khoản, Lịch và Cài đặt tài khoản đi
thẳng màn đích, Cài đặt chung không lặp Sao lưu/Kết nối/Giới
thiệu. Strip bỏ khối Blue đặc ô đang chọn: viền Blue quanh
avatar + tên Semibold Blue + gạch Blue nhỏ dưới tên, ô trong
suốt cùng kích thước. Chữ phụ mọi màn Android 9sp Inter
Light xám nhạt (#8A93A6 sáng / #8B96AC tối), tiêu đề giữ
nổi bật, Menu vẫn 1 trang. Token đôi một đậm một nhạt:
số phụ trước đậm/nổi, số tuần sau nhạt (strip pill, đầu
Menu, danh sách tài khoản, Desktop rail); một số giữ đậm,
không cắt %. Gồm mọi sửa 1.9.17.

## [1.9.17] - 2026-12-27

Android (versionCode 44, cài đè) + Desktop chung số phiên bản,
không đổi tính năng. Sửa thanh tài khoản theo ảnh chị Ha 15:19
27/12: ô đang chọn cùng kích thước/chiều cao ô thường, chỉ nền
Blue đặc bo góc; avatar viền trắng mỏng, bỏ vòng tròn trắng lớn;
pill token trắng chữ Blue đo theo nội dung, "100%·100%" hiện trọn
không cắt dấu %. Màn Đội Muse phối hợp gọn 1 trang: bỏ thanh Workflow xanh và
cặp nút Tất cả/Trao đổi chung trùng, thành viên chip 1 hàng,
khối trống quy trình thu nhỏ, Dùng mẫu có sẵn là nút phụ, chỉ
một nút chính xanh Gửi cho đội, giới hạn 1 dòng nhỏ cuối.
Đổi màu tài khoản: lưới swatch màu thật, màu đang chọn viền
đậm + tích trắng, chạm chọn đóng sheet (kể cả Kiểu giao diện).
Lịch gửi việc: sửa toggle panel không tính lại giờ (lịch không
gửi), trạng thái Bật/Tắt/quá giờ/lỗi rõ, file hiện tên+dung
lượng, gửi thất bại giữ lịch tự gửi lại 15 phút tối đa 3 lần
rồi giữ để Gửi ngay, log từng lần gửi.
Badge đỏ tin mới: nhận diện chấm xanh chưa đọc cạnh tên chat,
aria/badge số, dedupe theo href, quét lại khi trang chưa sẵn.
Mọi thứ còn lại giữ nguyên 1.9.16, không mất tính năng.

## [1.9.16] - 2026-12-27

Android (versionCode 43, cài đè) + Desktop giữ nguyên tính năng,
chung số phiên bản. Bản này chỉ bỏ/gọn trên điện thoại (Android)
theo yêu cầu của chị Ha 27/12; Desktop không đổi hành vi.
YouTube downloader: vẫn chỉ ghi nhận, CHƯA làm.

- Bỏ trên điện thoại: thanh thẻ (thẻ mới/đóng thẻ/nhóm thẻ/ghim
  thẻ), mỗi tài khoản một trang; dữ liệu thẻ cũ chuyển an toàn
  sang trang đang mở.
- Bỏ trên điện thoại: mục Công cụ trang — Đọc gọn, In/lưu PDF,
  Dịch trang, Trang tối, Tắt ảnh, Mở khoá sao chép, Chỉnh sửa
  trang, Tải media (kể cả quét media nền), Thẻ ẩn danh mới.
  Tải file một chạm im lặng vẫn giữ nguyên.
- Bỏ trên điện thoại: nhóm Hồ sơ (màn Hồ sơ, Mặc định, Tạo/Đổi
  tên/Xoá hồ sơ, Tài khoản theo hồ sơ, header nhóm trên thanh
  tài khoản). Tài khoản hiện phẳng; cấu hình sandbox hiệu lực
  của từng tài khoản (kể cả phần đang thừa hưởng) được chốt
  thành cấu hình riêng, không đổi hành vi, không mất đăng nhập.
- Giữ trên điện thoại, chuyển vào Cài đặt chung > Bảo mật:
  Khoá app bằng PIN (giữ nguyên PIN đã đặt, sinh trắc học,
  khoá thử lại) và WireGuard (giữ cấu hình đã lưu, vẫn ghi
  trung thực "Chưa kết nối", không giả lập tunnel).
- Font giao diện điện thoại đổi sang Inter
  300/400/500/600/700 (OFL, subset Latin + tiếng Việt, gỡ
  Be Vietnam Pro khỏi gói), thống nhất mọi màn, dialog, toast,
  thông báo tải, strip/badge, khoá PIN. Chữ phụ nhỏ hơn và
  nhạt hơn (10sp Inter Light, muted nhạt, tương phản sáng
  4.6 / tối 7.4), tiêu đề hàng Medium/SemiBold. Wordmark:
  Muse Inter Bold, LEHA Inter Light mỏng nhỏ xích xuống,
  mark M màu gốc không đổi.
- Vuốt ngang tin nhắn = trả lời ngay như app nhắn tin: tin
  trượt theo ngón kèm icon trả lời, qua ngưỡng thả tay thì
  trích dẫn tin đó vào ô soạn (nút trả lời gốc của trang nếu
  có), con trỏ sẵn sau trích dẫn, không tự gửi. Bỏ handler
  cũ chèn thô ký tự ">" dưới ô soạn. Cuộn dọc/link/nút/chọn
  chữ không bị chặn.
- Khôi phục lối vào "Kết nối chung" trong Menu (nhóm Hệ
  thống) và Cài đặt chung: đăng nhập một chỗ mỗi dịch vụ,
  cấp quyền cho các Muse dùng chung; khai báo VaultActivity
  trong manifest (process :vault riêng), dữ liệu vault cũ
  giữ nguyên.
- Trình bày lại logic, gọn một trang: Menu vừa một trang không
  cuộn ở khổ điện thoại phổ biến; một hệ mật độ/chữ/màu/icon/
  card duy nhất; hàng nhiều nút không còn bóp cột chữ; chữ
  không cắt cụt.
- Bỏ thêm trên điện thoại (27/12): Nhật ký hiệu năng, Cửa sổ
  nổi/tự nổi (kèm khai báo manifest), Tóm tắt thông báo, Tìm
  tài khoản, Gửi/Nhận trang cho Muse khác. Thông báo tải một
  chạm ở thanh trạng thái giữ nguyên.
- Badge đỏ số cuộc trò chuyện chưa đọc trên avatar (strip +
  Quản lý tài khoản + Desktop rail): 1 cuộc có tin mới = 1,
  2 cuộc = 2, 0 ẩn, trên 99 hiện 99+. Đọc nhẹ cùng nhịp token,
  ngủ đông không chạy nền (giữ số cuối), không đếm được thì
  không hiện số sai.
- Số token trên strip thu nhỏ thành một pill gộp
  "bổ sung·tuần" (vd 82%·64%), không khuất kể cả kèm badge đỏ
  99+ và tên dài; một số hiện một số.
- Menu sắp lại theo luồng: Thường dùng / Tài khoản / Trang
  hiện tại / Hệ thống, bỏ trùng Giao diện tối, Chế độ mượt,
  Đóng tất cả (về Vùng nguy hiểm trong Cài đặt chung), Sao lưu
  & khôi phục gộp một mục. Mọi màn trong rà logic, nguy hiểm
  cuối + đỏ.
- Font Inter áp toàn bộ giao diện điện thoại kể cả
  toast, dialog, thông báo tải xuống (layout riêng), strip/
  badge, màn khoá PIN.
- Nguyên bộ nhận diện gốc: trả logo chữ M viết tay màu gốc
  (Navy #0A1A54 / Blue #0047D6 / Cyan #00B2EB, nguyên chân chữ)
  cho icon app, logo trong app, header Menu và Desktop; màu
  giao diện theo palette gốc (accent Blue, Cyan tiết chế, nền
  #F6F7FA, chữ Ink #101626), sáng/tối như board mẫu trong
  docs/brand. Bỏ logo hình học "LeHa" đậm của 1.9.15.

## [1.9.15] - 2026-12-27

Android (versionCode 42, install-over) + Desktop, shared version.
Final gom 1.9.11-1.9.15. YouTube downloader: noted only, NOT in
this release (all YouTube download paths gated with a notice).

- Serious monochrome menu, one accent; smaller legible LeHa logo.
- Encrypted backup/restore (AES-256-GCM + PBKDF2) incl. sessions,
  restore without re-login; auto-backup requires passphrase.
- Profile PIN lock (PBKDF2) + biometric Android; incognito tabs
  and selective Burn wipe.
- EasyList-style adblock: @@ exceptions, ## cosmetic, counting,
  first-party exemption, allowlist, optional https list update.
- Tab groups + pinned tabs.
- WireGuard config import/validate/encrypted storage per profile;
  no in-app tunnel yet, status never fakes connected.
- Page editor (joking, local-only, lazy-loaded).
- Media downloader: sniff video/audio/image/HLS/DASH, max quality,
  unlimited background queue, resume, channel batch (TikTok/public)
  with dedupe/throttle. No DRM/paywall bypass, no watermark
  stripping.
- Performance guardrails: disabled features run no background work.


## [1.9.14] - 2026-12-27

Android (versionCode 41, install-over) + Desktop, shared version.

Hồ sơ hierarchy (Ha 27/12, Rapid Browser style): Hồ sơ → nhiều
tài khoản → nhiều thẻ.

- Profile groups (Android + Desktop): create/rename/delete a
  Hồ sơ, assign/move accounts to a profile; deleting a profile
  moves its accounts to Mặc định and never deletes accounts or
  logins. Profile-level sandbox defaults (proxy, identity/UA,
  privacy, adblock, page tools) are inherited by accounts in the
  profile ("Theo hồ sơ") unless the account sets its own
  ("Riêng", override flag per account, shown in UI). Effective
  settings = account override ?? profile ?? global default.
  Same profile shares sandbox defaults; different profiles are
  fully separate; every account still keeps its own
  login/cookies/partition (Desktop) or process + WebView data
  directory (Android). Account strip/rail groups accounts under
  a compact profile header; account management shows the profile
  per account with a move action; profile management lives in
  Menu → Hồ sơ (Desktop) and Cài đặt chung / Quản lý tài khoản
  (Android). New accounts pick a profile at creation.
- Migration, zero behaviour change: existing accounts land in
  the default profile "Mặc định". An account whose stored
  sandbox differed from the global default keeps it as a Riêng
  override (effective config identical); an account at defaults
  inherits Theo hồ sơ, resolving to the same effective config.
- Tabs within an account: multiple tabs per account (new /
  switch / close, compact tab strip with initial-or-favicon,
  title, close × and +), each tab its own URL/history/
  back-forward, same account login/sandbox/proxy. Tab list +
  active tab persist per account and restore lazily — only the
  active tab loads immediately, background tabs load on first
  switch. Cap 8 tabs per account with a clear message at the
  cap. Android: multiple WebViews in the account process.
  Desktop: multiple webviews in the account partition.
  Hibernation (gray/hidden) sleeps all tabs of the account;
  wake restores the active tab. Token/auto-approve operate on
  the active tab; background tabs do not auto-approve silently
  and their downloads still notify. Long-press (Android) /
  right-click (Desktop) a link offers "Mở trong thẻ mới".
- 1.9.13 preserved: Android per-account proxy apply via the
  vendored androidx.webkit 1.12.1 (android/vendor/, must still
  be dexed by build.sh) and the auto-approve Settings-dialog
  bugfix.

Note for release build: CI signing-key config + full-bleed
launcher logo from 1.9.9 are not in this package; reapply when
building, as for 1.9.10–1.9.13. The vendored AndroidX jars ARE
in this package.


## [1.9.13] - 2026-12-27

Android (versionCode 40, install-over) + Desktop, shared version.

- Android proxy now applies for real per account (fixes the
  1.9.12 limit): androidx.webkit 1.12.1 + annotation-jvm 1.8.1
  are vendored into the manual no-Gradle build
  (android/vendor/, Apache-2.0, pinned SHA256 checked in
  build.sh, see vendor/PROVENANCE.md). ProxyController
  (PROXY_OVERRIDE) is process-wide and each account slot is its
  own process, so the override is per-account. Applied before
  the first page load (cold load waits for the callback, 4s
  safety fallback), cleared when switched off, localhost always
  bypasses. Status is honest: Đang áp dụng / Đã áp dụng /
  Không hỗ trợ trên máy này (WebView provider without
  PROXY_OVERRIDE). HTTP proxy auth answered only to the exact
  configured proxy host from KeyStore-encrypted credentials;
  authenticated SOCKS5 remains a WebView limit, stated in UI.
- Identity/privacy script (navigator/userAgentData, DNT/GPC,
  timezone) now registers at document start via
  WebViewCompat.addDocumentStartJavaScript where supported,
  before the page's own scripts; onPageStarted fallback kept.
- Bug fix (Ha 27/12): tapping Cài đặt showed repeated
  "Đã tự duyệt" instead of Settings. Root cause: the Muse
  Settings dialog is also role=dialog and contains
  Cho phép/Xác nhận buttons, so auto-approve treated it as an
  approval prompt, hid it (silent mode) and clicked repeatedly.
  Auto-approve now only acts on small tool/permission prompts:
  dialogs with >5 buttons, form controls (switch/tab/select/
  textarea/text input), or settings wording with >3 buttons
  are never hidden/clicked. Approve log/toast deduped: once
  per prompt, chip at most once per 8s. Android + Desktop,
  regression tests added.

Note for release build: CI signing-key config + full-bleed
launcher logo from 1.9.9 are not in this package; reapply
when building, as for 1.9.10–1.9.12. The vendored AndroidX
jars ARE in this package and must be dexed by build.sh
(javac classpath + d8 inputs, multi-dex packaging handled).


## [1.9.12] - 2026-12-27

Android (versionCode 39, install-over) + Desktop, shared version.

Per-profile sandbox (Ha 27/12, inspired by Rapid Browser —
architecture insight only, no code/assets copied): every account
profile is its own sandbox with isolated identity settings,
stored per account; defaults keep previous behaviour.

- Browser identity per account: UA presets (Mặc định, Firefox
  PC, Chrome PC, Safari macOS, Chrome Android on Android),
  desktop-site toggle, userAgentData spoof/removal consistent
  with the preset (Android JS + Desktop sec-ch-ua header strip).
- Proxy per account (http/https/socks5 host/port/auth): Desktop
  applies fully via session.setProxy per partition. Android
  stores validated config with the password encrypted via
  AndroidKeyStore; applying needs AndroidX WebKit
  ProxyController, which this pure-Java no-Gradle build cannot
  bundle (aapt2+javac+d8, android.jar only) — guarded
  reflection probe reports UNAVAILABLE and the UI says so
  plainly instead of faking it. Multi-profile AndroidX is
  likewise unavailable; the sandbox boundary on Android is the
  existing per-slot process + separate WebView data directory.
- Privacy per account: block third-party cookies, WebRTC hide
  IP (Desktop disable_non_proxied_udp; Android WebView has no
  API, stated in UI), DNT/Sec-GPC, timezone override
  (Desktop CDP, Android JS Intl — limits documented).
- Ad/tracker blocker per account: built-in tracker domain
  list, blocked counter shown in settings, never blocks
  muse.ai/anthropic/auth or the main frame.
- Page tools: reader mode, print/save PDF, translate, dark
  pages, no-images, unlock copying. Settings section
  "Danh tính & sandbox" per account, compact readable rows.

Note for release build: CI signing-key config + full-bleed
launcher logo from 1.9.9 are not in this package; reapply
when building, as for 1.9.10/1.9.11.


## [1.9.11] - 2026-12-27

Android (versionCode 38, install-over) + Desktop, shared version.

Token badges (Ha 27/12): two badges only when the account really
has both meters (additional % or unlimited, plus weekly),
additional first. No additional token -> single weekly badge;
the "--" supplementary placeholder is gone from strip/rail,
Status, Menu Token item, Team/router cards and tooltips.
Additional-only shows the single additional badge; a stored
additional value keeps showing.

Hibernation (Ngủ đông) replaces plain Off with two modes:
(1) Ngủ đông hiện xám — stays on the strip/rail with avatar,
icon, badges and name fully grayscale plus a Ngủ đông label;
tapping offers Đánh thức and never loads the page while asleep.
(2) Ngủ đông ẩn — hidden from the strip/rail, account still
there sleeping; wake from account management/settings. Both
modes stop all background activity (token fetch, auto-download,
auto-approve, keep-alive, scheduled jobs paused not deleted),
never load WebView/process, and keep login/session exactly as-is
for next week. Choose Đang thức / Ngủ đông hiện xám / Ngủ đông
ẩn in account settings, management, long-press/context menu or
Dashboard; Status shows the mode; router proposals exclude both
modes. Legacy off=true migrates to hibernate-hidden; config
stays back-compatible (off remains derived from sleepMode).

Base note: CI signing-key config + full-bleed launcher logo from
public 1.9.9 are NOT in this source package: Muse Main must
re-apply/keep both when building 1.9.11. Windows unsigned.


## [1.9.10] - 2026-12-26

Android (versionCode 37, install-over) + Desktop, shared version.
Fixes Menu text clipping seen on the public 1.9.9 build: menu cells
were fixed at 44dp tall while holding a title + secondary line, so
the secondary text bottom was clipped, and single-line titles in
half-width cells ellipsized into unreadable text. Two-line rows now
min 52dp with wrap-content cell height, titles/secondary wrap up to
2 lines with no ellipsis (Android Ui.row + menu grid; Desktop menu
rows wrap, min-height 52px); same wrap fix on workflow cards and
the account switcher. Single-line rows keep the compact 44dp Menu
density. Windows build is unsigned (SmartScreen may warn).

Base note for whoever builds this: public 1.9.9 (commit aa51443
line) = the 1.9.8 package + version bump 1.9.9/versionCode 36 +
fixed CI signing-key config + full-bleed launcher logo. The CI
signing config and full-bleed launcher logo are NOT in this source
package (built from the 1.9.8 copy): Muse Main must re-apply/keep
both when building 1.9.10, or send that diff back. In-app logo
padding is unchanged; only the launcher icon is full-bleed.

## [1.9.8] - 2026-12-26

Android (versionCode 35, install-over) + Desktop, shared version.
Renumbered from the unreleased 1.9.7 package below to avoid clashing
with the public GitHub Release v1.9.7, which is a different build;
contents are otherwise unchanged from that package (one-tap silent
downloads, light token read, two token badges with supplementary
first and always visible, account Off/On, auto-approve silent +
hide, external links, Menu-density UI on every screen, Đội Muse
workflow templates, About screen, logo safe padding, tooling
configs). Windows build is unsigned (SmartScreen may warn); update
is manual via the GitHub release page until a signed updater trial
passes.

## [1.9.7] - 2026-12-25

Android (versionCode 34, install-over) + Desktop, shared version.
Windows build is unsigned (SmartScreen may warn); update is manual
via the GitHub release page until a signed updater trial passes.

- One-tap silent downloads: any file link (incl. Drive file tap
  inside Drive, Docs/Sheets/Slides export, query download links)
  downloads immediately; nothing pops up in-app (no chip/toast/
  auto-installer), only a silent low-importance shade notification
  from tap time, one notification id per download, 4-way parallel
  Range for files >= 4 MB, fail-fast deterministic errors, Drive
  folders stay browsable. Desktop download toasts removed.
- Token read is light in auto mode (existing payload/cached
  action-id, at most one short POST; no deep chunk scan, seed
  fetch, or 20/60/180s retry chain; deep scan only on manual
  "Làm mới % token"), deferred while the page is busy, with
  per-account cooldown and scan logging. Fixes ~10s reload feel.
- Two token badges, additional/infinite FIRST then weekly:
  "Token bổ sung Y%"/∞ (violet) before "Hạn mức tuần X%" (level
  colour). Both slots are ALWAYS visible (strip/rail, Status
  rows, Menu Token item): unknown supplementary shows a "--"
  placeholder, never hidden, never a fake 0%. Parser also reads
  extra/bonus/top-up/purchased labels and
  additionalPercentUsed/PercentRemaining flight keys. Badges
  render immediately from stored data and survive switching.
- Account Off/On (Android + Desktop): Off hides the account from
  the strip/rail and pauses token read, auto-download,
  auto-approve, keep-alive and scheduled jobs (paused, not
  deleted) while keeping the login/session exactly as-is;
  turning On from account management/settings restores it with
  no re-login.
- Add account is faster: no token read on the new account's login
  page, no double whole-config fsync on Desktop create, timing
  logged (tap -> save/open -> ready).
- Auto-approve silent + hide actually works: pre-existing, long
  in-chat, stacked, shadow-DOM/iframe approval cards recognised,
  safety-net rescan, click retries while hidden; payment and
  irreversible prompts are never auto-hidden or auto-approved
  (narrow payment matching: bare price/subscription/billing no
  longer blocks).
- External links open the system browser (incl. GitHub release
  pages; GitHub login/OAuth stays in-app), internal Muse/auth
  navigation stays in-app, download links keep the download flow.
- One Menu-density UI system on EVERY screen (Ha 25/12: other
  pages compact like the Menu sheet, Menu not enlarged): row
  44, icon box 30, margin 12, header 48, title 16, input/button
  44 (Android dp + Desktop px), Team/Status/settings/schedule/
  downloads/log/About all on the same density, grouped cards,
  About screen redone
  ("Không gian làm việc đa tài khoản Muse trên Android và
  Windows.", version/date/Le Ha/Apache License 2.0, GitHub +
  Kiểm tra cập nhật), logo safe padding (Android adaptive inset
  20%/side, Desktop ~14%/side, contain not cover).
- Đội Muse built-in workflow templates: six automatic
  token-optimizing workflows (Brief một lượt tới final, Gom bổ
  sung theo phiên bản, Ảnh lỗi thành brief sửa, Điều phối theo
  token, Kiểm chéo/bàn giao chuẩn bằng chứng, Theo dõi điểm
  chặn duyệt) with trigger/steps/token-saving/stop points,
  status (Chờ duyệt/Đang làm/Chờ kiểm chéo/Chờ chị chốt/Hoàn
  tất/Tạm dừng) and token/Off account cards (additional/infinite
  badge first). Router only proposes assignment from stored
  token/Off state (excludes Off and 0%-both accounts); Ha taps
  to assign — no auto-assign, auto-send, publish, payment or
  delete. See docs/WORKFLOWS-1.9.8.md.
- Tooling configs added (test/CI only, no runtime change):
  Style Dictionary tokens, Playwright + Maestro smoke flows,
  Dependabot, CodeQL, Gitleaks, OSV-Scanner. electron-updater
  and Sentry deferred (see docs/TOOLS-1.9.8.md).


## [1.9.6] - 2026-12-25

Android (versionCode 33, install-over) + Desktop, shared version.
Token percent background fetch deepened on both platforms (same core):
embedded __NEXT_DATA__/RSC flight first, cached subscription action id
with stale-id rediscovery, server-HTML chunk seeding, priority chunk
scan with webpack runtime-map lazy chunks last, candidate ids tried as
found with scan resume, then discovered same-origin /api usage
endpoints. Every read leaves diagnostics (source, chunks scanned, or
the exact failure reason such as 401/not signed in, action not found,
POST status, 200 without percentUsed) shown in the Token menu/tooltip
instead of a bare "--"; failed auto reads retry bounded
(20s/60s/180s) then stop, still no navigation, Settings visit,
polling loop, or reload. Menu compacted to one page on both
platforms: smaller Inter text, tighter rows/groups, inline context
notes (Desktop) and a 2-column compact grid (Android), no function
removed.

## [1.9.5] - 2026-12-24

Android (versionCode 32, install-over) + Desktop, shared version.
Token percent now reads automatically in the background per account
(open/switch/load, throttled, cached; no navigation, Settings visit,
polling loop, or reload) with hardened subscription-action discovery
across lazy chunks and stale-id rediscovery. Account names are bold,
Back/Add chrome buttons are removed (add account lives in Menu;
system/keyboard back unchanged), Inter is bundled everywhere for
correct Vietnamese diacritics, and menus are regrouped logically.
GitHub Actions portable build fixed: electron-builder is invoked via
its JS entry point instead of the Windows .cmd shim (spawn EINVAL),
and CI/release now require both Setup and portable zip artifacts.

## [1.9.4] - 2026-12-24

Android (versionCode 31, install-over) + Desktop, shared version.
Deep reload fix for Desktop: removed the token fetch/XHR observer
that cloned /api/ responses (including streaming chat), throttled
the auto-approve DOM scan during streaming, skipped identical
state pushes and tab-strip rebuilds, kept meta.ai navigation
in-app, raised the warm-account floor to 15, and the installer
now closes a running/tray copy before upgrading. Added
nav-diagnostics.log in userData recording every main-frame
navigation with its trigger (manual/page/crash/job/team/blocked).

## [1.9.3] - 2026-12-24

Android (versionCode 30, install-over) + Desktop, shared version.
Removed automatic reload/polling loops, single token badge,
Desktop account bar on the left, rounded logo corners, restored
the in-app Team Muse frame.


## [1.9.2] - 2026-12-24

Android (versionCode 29, install-over) + Desktop, shared version.
Drive/file link taps now download in the background with the original
filename and no covering sheet/modal (Android opens the system installer
for APKs; Desktop saves installers without auto-running them). Silent
auto-approve, only when explicitly enabled per account (default off),
hides the approval dialog/backdrop before clicking and shows a brief
status chip; payment and irreversible prompts stay visible.

## [1.9.1] - 2026-12-24

Android (versionCode 28, install-over) + Desktop, shared version.
Token percent now reads in the background: the shell calls the same
subscription counter the Settings -> General -> Usage dialog calls,
inside each signed-in account page, with no Settings open, no
navigation and no reload. The per-deploy action id is discovered
from the page's own chunks and cached only after a successful read.
Badge + ring update per account; unknown still shows --.

## [1.9.0] - 2026-12-24

Clean Muse-only rebuild from the 1.8.12 base line (five versions back), retaining later token/performance/download fixes. Desktop and Android: top Muse account tabs only, no left auxiliary sidebar, no other apps/connectors/library/cross-app team injection, compact menu, preserved Muse sessions/partitions/backup, warm tabs, manual reload only (no auto-reload loops), token badge+ring, back/reload, drag reorder. Repeated script-injection toasts removed.


## [1.8.17] - 2026-12-23

Desktop: fixed auto-reload loop — no automatic webview reload on load failure/crash/watchdog/popup close (manual reload card only), single-shot crash recovery with 2-minute circuit breaker, token scan active-account only every 5 minutes and skipped while loading/fresh, tab-title poll active tab every 10s, automation injection deduped/throttled and removed from in-page navigation/tab switch/token update/settings saves, background throttling off for warm views.

## [1.8.16] - 2026-12-23

Desktop only. Token-percent badge fix: muse.ai shows usage only in
Settings -> General -> Usage ("Free plan - X% used", plus a separate
"Additional tokens" meter), so the 1.8.13 chrome scan stayed "--".
The page preload now observes the usage counter the signed-in page
itself loads (percent number only, no extra requests), the scanner
reads the Settings dialog and every tab (active first), rescans on
page load/switch and every 60s, and caches the last known value per
account with its update time. Badge and ring are larger, the percent
is also printed beside the account name, and right-clicking an
account offers "Làm mới % token" and "Mở Usage (Cài đặt → Chung)"
manual fallbacks. Other apps/connectors unchanged.

Android 1.8.16 (versionCode 26, install-over): Muse-only build.
Removed other apps (Gemini/Meta AI/ChatGPT account types), the
Kết nối/connectors Vault and the shared Library from the Android
APK; Team Muse stays, Muse accounts only. Legacy non-Muse accounts
migrate to Muse and their old home pages do not reopen; old backups
containing library data still restore (library part ignored).
Token %: same Usage-dialog root cause as Desktop; scanner now reads
the Settings -> General -> Usage weekly meter (never the Additional
tokens meter), embedded payload keys and dialogs, caches per
account, badge no longer clipped, and Menu -> Tự động -> Token còn
lại manually refreshes / opens Usage in the account session.
Automation full-DOM scans are throttled to at most one per 1.5s
during streaming mutations.

## [1.8.15] - 2026-12-23

Android only (versionCode 25, install-over). Performance deep fix for
slow loading/lag: fast state writes no longer snapshot+fsync on every
SPA history/pause/page-finish (main-thread jank), settings reads are
cached by mtime, unchanged state saves are skipped, perf log is async,
cookie flush throttled to 30s, chat-title changes debounce the account
strip rebuild (and unchanged titles never rebuild), spellcheck/title
interval DOM scans replaced by focus/title observers with a 20s
visible-only fallback, automation scan debounce 0.9s->1.6s and
approve safety scan 6s->12s, token scan 90s->180s with freshness
skip, page scripts injected in one bridge call, progress-bar updates
throttled, renderer priority important, WebView cache released on
critical memory trim. Warm WebViews, sessions and drafts unchanged.

## [1.8.14] - 2026-12-23

Android only (versionCode 24, install-over). Google Drive file links
tapped in chat now download directly in the background (progress chip
+ notification, no covering sheet, no Drive preview page); the Drive
preview download button is intercepted the same way, with confirm /
virus-scan interstitial parsing, cookie handling, alternate Drive
endpoints on HTML/login responses, original filename from
Content-Disposition, and the system installer opened for APKs.
Visible Back button in the top bar beside Reload; system/gesture back
navigates WebView history instantly and never finishes or reloads the
warm account page (draft/scroll preserved).

## [1.8.13] - 2026-12-23

Android (versionCode 23, install-over) + Desktop, shared version.
Remaining-token indicator on every Muse avatar: tiny percent badge
on the corner (option 1) plus a progress ring around the avatar
(option 2), colour-coded green/amber/red, unknown shows --. Values
are read from Muse page account chrome / usage-labelled elements
(never chat content), cached per account, refreshed on switch and
periodically. Performance: account/state caches, deferred token
scans, slower background DOM scans, staggered background tab-name
polling, strip rebuild skipped when unchanged, warm tabs kept with
no reload on switch.

## [1.8.12] - 2026-12-23

Android only (versionCode 22, install-over). Drag to reorder accounts in
the top strip: long-press lifts the icon, drag left/right with live gap
movement and edge auto-scroll, release to persist the order. Releasing
without moving still opens the account menu, which also gains
move-left/move-right actions for accessibility. Dragging never switches
accounts.

## [1.8.11] - 2026-12-23

Android only (versionCode 21, install-over). Always-visible reload button
in the top account strip (icon + label, beside Add/Menu); the icon spins
while the page loads and tapping again stops the load. Reload happens in
place in the same account WebView/profile, preserving the signed-in
session; the composer draft is captured first and restored after reload
when the page returns with an empty composer.

## [1.8.10] - 2026-12-23

Android only (versionCode 20, install-over). Background downloads with a
non-blocking progress chip + notification (no modal), Google Drive
confirm/virus-scan interstitial handling with account cookies, automatic
retry queue, original filename preserved, APK opens the system installer
after download.

## [1.8.9] - 2026-12-23

Android (versionCode 19, install-over) + Desktop.

### Fixed
- Reload no longer blanks the main page: clicking reload or
  Ctrl+R only reloads the visible page. Account, top tabs and
  active tab are preserved by an invariant in main + renderer
  (created accounts => activeSlot is never 0, tab strip never
  hidden, Add-account empty state never shown), with a regression
  test simulating the reload state push that reset activeSlot.
  Failed loads retry with backoff, renderer crashes recreate the
  view, and a visible error card offers reload/home.
- State restore: atomic config writes with .bak snapshot and
  recovery (main -> .bak -> .tmp) on Desktop and Android; account
  lists are union-merged on recovery so accounts/tabs are never
  lost to one truncated write. Active account/app persist.
- Google/Gemini sign-in, deeper legitimate identity: popup on the
  same session/partition with opener preserved, no native menu,
  clean Chrome UA + client hints, Electron fingerprints removed
  (navigator.webdriver=false, no window.process/require/module),
  WebAuthn/passkey + media permissions for trusted auth origins.
  Android gets a real same-profile popup window instead of
  destroying the child. Honest limit: Google may still refuse
  embedded-shell sign-in; system-browser fallback is offered and
  that session does not transfer. No bypass is claimed.
- Logo never clipped: padding + object-fit/FIT_CENTER everywhere,
  smaller avatar circles/rings; left bars narrower, top tabs
  shorter, avatars smaller and never clipped.

### Added
- Shared library redesign (Desktop + Android): logical tabs
  Kiến thức / Phong cách / File with counts, search
  (diacritic-insensitive on Desktop), tag filter, item cards and
  a clear approval queue with diff summary before sync.
- Team one common frame (Desktop + Android): user + every
  Muse/app in a single chronological frame with presence/typing/
  status, threads, product cards, image/file cards, auto-relay
  into each target's composer (toggle; off = held for approval),
  and explicit approve/reject. Held relay targets survive restart.


## [1.8.8] - 2026-12-23

Desktop-only release (Android stays 1.8.7; platform-only fixes bump
only that platform).

### Fixed
- Desktop Google/Gmail/Gemini sign-in: popups now open as a real
  in-app window on the opener's session/partition with
  `window.opener` preserved, instead of replacing the current page
  or spawning a default Electron window with the
  File/Edit/View/Window menu. Every webContents (account, app,
  connector, sign-in popup, shell) gets the same popup routing
  before any page can call `window.open`; unrelated links go to the
  system browser. Electron identity signals are removed from the
  user agent, `sec-ch-ua` client hints (including the
  full-version list and case-variant duplicates),
  `navigator.webdriver` and `navigator.userAgentData` brands.
  Honest limit: Google may still refuse sign-in inside any
  embedded shell; the fallback bar says so and offers the system
  browser, noting that session does not transfer into MuseLEHA.
- Desktop click/hover jitter: the account strip and tab strip no
  longer scroll themselves into view on every re-render (only on a
  real switch, scroll position preserved), scrollbar space is
  reserved so columns never narrow under the cursor, hover/active
  states no longer move or re-weight labels, the Google fallback
  bar overlays instead of pushing content down, and context menus
  are measured hidden before they appear.

### Added
- Desktop themes: Mono, Warm and Midnight palettes, each with
  Light / Dark / System mode, persisted and selectable in
  Settings (the sidebar button still cycles the mode).
- Desktop collapsed account column and icon rail show an instant
  custom tooltip on hover/focus, with no native-title delay.

### Changed
- Desktop pin-panel now docks the panel into the layout as a grid
  column (content shrinks beside it, no overlay); unpinned keeps
  the overlay drawer. Pin state persists.
- Desktop Team drawer and Team panel reordered compactly:
  members & roles, workflow, feed, then composer / send-file.

## [1.8.7] - 2026-12-23

Unified Android + Desktop release (same version both platforms).

- Enter key setting on both platforms: Enter = Send or Enter = New line,
  Shift+Enter does the opposite; persisted and injected into every
  account/app composer (IME composition is never intercepted).
- Android synced to the Desktop model, adapted for mobile: final logo,
  public copy (no personal approver wording; "by Le Ha" only in the
  copyright line), five preset Team workflows, shared knowledge/style
  library with approval gate/version/rollback and context pack in team
  prompts, Master UI choice sheets, spellcheck permanently off,
  chat-name in the account strip/task description, deduplicated menu
  (home/reload rows removed), shared connectors. Android cap stays 15,
  top account strip, no left rail/pinning.
- Android backup now includes the shared library and team workflows.
- Android versionCode 17, same signer (install-over).

## [1.8.6] - 2026-12-23

### Changed
- Desktop: native title bar hidden. Frameless window with a compact
  in-app drag bar (no logo/name), custom minimize/maximize/close
  controls, double-click to maximize; thick frame keeps Windows
  Snap, split-screen, resize edges and screenshot capture working.
- Desktop: app rail (column 1) is icon-only for every app, with the
  app name as a hover tooltip.
- Desktop: add-account button is a plain "+" in the account column;
  the duplicate add-account, home, reload and find-in-page entries
  were removed from the right-hand menu, and find-in-page moved to
  a search icon on the address bar (Ctrl+F still works).

### Added
- Desktop: collapse/expand toggle for the account column (chevron,
  always visible, Ctrl+B), persisted; collapsed accounts are
  icon-only with tooltips.
- Desktop: pin-panel toggle, persisted; a pinned panel stays open
  on outside click, re-click and Esc (the X button still closes it).

### Fixed
- Desktop: choosing an item in a dropdown no longer collapses the
  side panel (the dropdown was counted as an outside click).

## [1.8.5] - 2026-12-23

### Added
- Two-column left sidebar on Desktop: column 1 lists apps (Muse, Gmail, Facebook, Zalo, ChatGPT, Gemini, Meta AI and custom apps), column 2 lists the accounts of the selected app. Functions are no longer duplicated between the sidebar and the right-hand panels.
- Team panel on the right: live team feed, drag-and-drop / paste / attach files and images with thumbnails, send to one account, a role or the whole team, product cards with Approve / Reject, and a live Do - Cross-check - Finalize pipeline. Two coordination modes: owner-coordinated, or main-Muse-coordinated. Five ready-made workflow templates (Do-Cross-check-Finalize, Research-Synthesis, Code-Review-Test, Design-Critique, Content-Editing), including cross-app teams (Muse, Gemini, Meta AI, ChatGPT and custom apps).
- Shared library: knowledge and style notes, code, images, files, documents, spreadsheets, PDFs, links and prompts with previews, tags and search, version history with rollback, and an approval gate (on by default) - nothing syncs to accounts before the owner approves it. Approved context packs are delivered per account with per-account version status, and the library is included in backups.
- Final brand mark (logo option 5, wordmark font 5) used consistently for the app icon, installer, sidebar and About dialog. "by Le Ha" appears only in the copyright line.
- Master UI dropdowns replace every native select: rounded cards, check mark on the selected item, hover state, light/dark themes, arrow-key / Enter / Esc support, click-outside to close.
- Hardware-acceleration toggle in Settings for screenshot tools that capture a black window (applies after restart).

### Changed
- Tab titles follow the open conversation/page name for every account and every app, including background tabs; a manually renamed tab keeps its name.
- Spellcheck underlines are disabled permanently in every session and composer.
- Recent-download cards have proper inner padding, ellipsised filenames, size / time / account metadata and an open-folder action.
- Public wording pass: no personal names in the UI (for example "Auto-approve / Main Muse approves"), default display name "You", editable.

### Fixed
- Google/Gmail sign-in: plain Chrome user agent and matching client hints on every session, no Electron/app tokens, no automation flag; honest system-browser sign-in fallback when Google still refuses the embedded shell.
- Window compatibility: standard native frame, never always-on-top, content protection off, no transparency/overlay, so screenshot and split-screen tools see a normal window.
- Removed the duplicate logo; one brand mark in the sidebar (expanded and collapsed), distinct collapsed-layout icon.

## [1.8.4] - 2026-12-22

### Fixed
- Desktop tabs are named after their chat/thread automatically
  instead of the generic page title ("Chat — Muse 3"), updating live
  when the thread changes or is renamed in Muse. Double-click a tab
  (or right-click > Rename tab) to rename it inline; custom names win
  over the automatic name, persist per account and thread across
  restarts, and right-click > "Reset to chat name" restores the
  automatic name. Duplicate tabs on the same chat are numbered.
- Composer drafts no longer resurrect sent text: sending (send button
  or Enter) clears the saved draft for that account, tab and thread
  as soon as the composer empties, so returning to the chat cannot
  cause a double send. Unsent drafts are still restored.
- Panels (dashboard, menu, settings, connectors, team), menus and
  popovers toggle closed on the same button, on outside click
  (including clicking the page) and on Esc; the X button remains
  optional.
- Collapsed 56px sidebar rail: logo, expand chevron, account avatars,
  rings and status dots are centred and fully inside the rail.
- Team fast bus: workflow input files are attached to the Do step,
  downloaded output is collected and attached to Cross-check
  immediately, review files return to Do and the final step waits for
  one-click approval; the Team workspace folder
  (`Documents/MuseLEHA/Team/<workflow>/{input,output,review,final}`)
  is silent storage/audit. Manual direct file sending between any two
  accounts, per-role file/module ownership and a merge checklist.
- Expandable apps: catalog presets (Facebook, Zalo Web, Gmail, Meta
  AI, ChatGPT, Gemini, YouTube, TikTok, GitHub, Google Drive,
  WhatsApp Web, Telegram Web) plus custom apps (name, URL, icon,
  colour), each with isolated partitions, unlimited accounts per app
  and top tabs; rename/delete/reorder.
- Unlimited Muse accounts and apps (the 15-account limit is gone);
  configurable warm-account limit for performance; collapsed sidebar
  single-column scroll or 2-column grid (Settings + quick toggle,
  persisted); sidebar search/filter; expanded sidebar scrolls.
- Full backup of every partition plus config/tabs/team workflows
  (optional password) and automatic daily/weekly backup with
  destination folder, retention, run-now, status and notification.


## [1.8.3] - 2026-12-22

### Fixed
- Desktop full-frame layout: the app now uses a fixed grid shell
  (sidebar + tab strip + toolbar + page) pinned to the window frame,
  the account page fills the remaining area exactly at every window
  size, Snap layout and DPI scale, and the side panel overlays the
  page instead of squeezing it. UI scale now zooms the app chrome
  only, never the page area.

## [1.8.2] - 2026-12-22

- Desktop architecture fix: account pages are now DOM `<webview>`
  elements in the flex layout (`persist:accNN`, connectors
  `persist:vault`) instead of a native view layer with manual bounds,
  so the Muse page always fills the window, the composer stays
  visible, and panels/dialogs overlay above the page.
- Windows Snap / split-screen: standard resizable frame, fluid
  layout at half/quarter widths, sidebar auto-collapses below 900px,
  panel overlays full-height below 700px, DPI scaling handled by
  Chromium layout.
- Existing logins migrate automatically from the old partition names.
- Chrome-like per-account tab strip (restore, Ctrl+T/W/Tab, drag
  reorder), page zoom 50-200% per account (Ctrl+=/-/0, pinch),
  interface scale 80-150%, redesigned About dialog and a
  professional copywriting sweep (EN/VI).

## [1.8.1] - 2026-12-22

- Desktop: web view now follows window resize/maximize/restore and
  sidebar/panel changes; composer stays visible.
- Desktop: settings/quick panel is never covered by the web layer.
- Desktop: narrower left sidebar (176px, 56px collapsed), icon-only
  menu button.



## [1.8.0] - 2026-12-22

Desktop public-grade rebuild: collapsible left account sidebar,
compact Master UI, Light/Dark/System theme, full English/Vietnamese
UI, Ctrl+K command palette, Ctrl+Tab switching, status dashboard,
settings export/import, GitHub-releases update check, panel/dialog
z-order fix over the web view, and one-command NSIS Setup + portable
zip build (`npm run dist:win`). Drive distribution keeps only the
latest version.


## [1.7.5] - 2026-12-22

### Fixed

- Desktop branding is now one unified logo mark everywhere: the same
  eight-point teal-to-blue spark in the app icon, header, empty state,
  account avatars and About dialog (previously the Windows icon, the
  blue empty-state tile and the outline avatar mark all differed).
- Desktop buttons and labels no longer break mid-phrase: buttons are
  nowrap with content-sized minimum width, and menu labels truncate
  with an ellipsis instead of wrapping onto broken lines.
- Android performance: smooth mode pauses page scanning for hidden
  accounts and returning to the app no longer reloads the page.

## [1.7.4] - 2026-12-22

### Added

- Delete an account completely from the long-press account menu or
  Manage > Manage accounts: login, profile and schedule for that slot
  are removed and the freed slot is reused by "+ Add". Deleting the
  last account leaves one fresh empty slot.
- Delete a shared connector together with its login session from the
  connector detail screen.
- Professional GitHub repository layout: Android source under
  `android/`, Windows desktop under `desktop/`, CI builds for both,
  tag-driven GitHub Releases, Apache-2.0 licensing.

### Changed

- Removed the account pinning/priority feature entirely, in line with
  the 1 account = 1 Muse model: accounts always appear in slot order,
  with no pin toggle, star badge or priority reordering.
- Code comments standardized to professional English with SPDX
  Apache-2.0 headers.

## [1.7.3] - 2026-12-22

### Fixed

- Tapping an attached file in chat now always downloads it, keeping
  the original filename and extension, with progress and retry into
  `Downloads/MuseLEHA/<account>/`.

## [1.7.2] - 2026-12-22

### Fixed

- Download filename resolution and manual-download classification for
  document, image, video, audio and archive links (never a domain
  name, never `.bin`).

## [1.7.0] - 2026-12-21

### Added

- Master UI: Muse logo, MuseLEHA name and current account in the
  header, Team Muse button in the header, top account avatar strip
  with a fixed "+ Add" button, icon-plus-label grouped menus
  (Page / Automation / Data / Manage), in-place light/dark theme.
- Team Muse coordination: Do, Cross-check and Finalize roles,
  scheduled wake-ups, file exchange, bounded rounds, owner approval
  gate, one-tap templates and step logs.
- Shared connectors vault: one login per external service, granted
  to accounts for a limited time with revocable, logged access;
  connectors are separate from the account strip.
- Silent auto-approve as a visible per-account function, off by
  default, never for payment prompts, with an approval log.

## [1.6.0] - 2026-12-21

### Added

- Scheduled sending with exact date and time and attachments.
- Backup/restore preserving login sessions, optional AES-256-GCM
  password encryption, automatic backups, PIN/biometric app lock,
  per-account settings cloning, separate windows and
  picture-in-picture.

## [1.5.0] - 2026-12-21

### Changed

- Layout model settled: account avatars on top, instant in-place
  switching without reload or draft loss, notes only in
  edit/settings, rename and custom avatar per account.

## [1.0.0] - 2026-12-21

### Added

- First MuseLEHA release: multiple isolated Muse accounts in one
  Android app, each with its own profile, settings and downloads.
