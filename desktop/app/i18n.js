'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Bilingual UI strings (Vietnamese source, English translation).
 * The renderer authors labels in Vietnamese; when English is selected
 * this module translates text nodes and label attributes in place,
 * including dynamically rendered panels and dialogs.
 */
(function () {
  const EN = {
    'Chủ đề': 'Theme', 'Thành viên & vai trò': 'Members & roles',
    'Quy trình': 'Workflow', 'Trao đổi': 'Feed',
    'Chủ đội': 'Team owner', 'Thành viên': 'Member',
    'Chưa có thành viên.': 'No members yet.',
    'Chưa chuyển file nào.': 'No files exchanged yet.',
    'Chưa có quy trình nào — chọn một mẫu ở trên.':
      'No workflow yet - pick a template above.',
    'Mở trình duyệt hệ thống': 'Open system browser',
    'Google có thể chặn đăng nhập trong app nhúng. Đăng nhập bằng trình duyệt hệ thống thì phiên đó không tự chuyển vào MuseLEHA.':
      'Google may block sign-in inside an embedded app. Signing in in the system browser does not transfer that session into MuseLEHA.',
    'Thêm': 'Add', 'Menu': 'Menu', 'Tài khoản': 'Accounts',
    'Tab mới': 'New tab', 'Đóng tab': 'Close tab', 'Muse': 'Muse',
    'Đổi tên tab': 'Rename tab', 'Đặt lại tên chat': 'Reset to chat name',
    'Ứng dụng': 'Apps', 'Thêm ứng dụng': 'Add app',
    'Tìm tài khoản, ứng dụng…': 'Search accounts, apps…',
    'Kiểu thanh thu gọn': 'Collapsed sidebar layout',
    'Thu gọn: 1 cột': 'Collapsed: single column',
    'Thu gọn: lưới 2 cột': 'Collapsed: 2-column grid',
    '1 cột': 'Single column', 'Lưới 2 cột': '2-column grid',
    'Sao lưu tự động': 'Automatic backup',
    'Gửi file trực tiếp giữa các Muse': 'Send files directly between Muses',
    'Chuyển file trực tiếp': 'Direct file transfers',
    'Mở thư mục Team': 'Open Team folder',
    'Duyệt Chốt ngay': 'Approve final now',
    'Bước xong, chuyển tiếp': 'Step done, continue',
    'Đính kèm ngay': 'Attach now',
    'Thu phóng trang': 'Page zoom', 'Tỷ lệ giao diện': 'Interface scale',
    'Phiên bản': 'Version',
    'Không gian làm việc Muse đa tài khoản': 'Multi-account Muse workspace',
    'Không gian làm việc đa tài khoản Muse trên Android và Windows.':
      'Multi-account Muse workspace on Android and Windows.',
    'Quản lý tối đa 15 tài khoản độc lập': 'Manage up to 15 independent accounts',
    'Chuyển tài khoản nhanh, giữ phiên làm việc riêng':
      'Switch accounts fast, each session stays separate',
    'Đội Muse phối hợp giao việc và kiểm chéo':
      'Team Muse coordinates tasks and cross-checks',
    'Tự duyệt, tự tải file và lịch gửi việc theo từng tài khoản':
      'Auto-approve, auto-download and scheduled tasks per account',
    'Ngày phát hành': 'Release date', 'Phát triển bởi': 'Developed by',
    'Giấy phép': 'License', 'Trao đổi chung': 'Shared feed',
    'Gửi tới': 'Send to', 'Chủ đề khác…': 'Other topics…',
    'Nhắn chung cho cả đội/giao việc…': 'Message the whole team/assign a task…',
    'Hạn mức tuần còn': 'Weekly limit remaining',
    'Token bổ sung còn': 'Additional tokens remaining',
    'không hết hạn': 'never expires',
    'Website': 'Website', 'GitHub': 'GitHub',
    'Thêm tài khoản': 'Add account', 'Đóng': 'Close', 'Huỷ': 'Cancel',
    'Lưu': 'Save', 'Xoá': 'Delete', 'Sửa': 'Edit', 'Mở': 'Open',
    'Quay lại': 'Back', 'Tiến': 'Forward', 'Tải lại': 'Reload',
    'Trang chủ Muse': 'Muse home', 'Sao chép liên kết': 'Copy link',
    'Mở bằng trình duyệt': 'Open in browser', 'Thu nhỏ': 'Zoom out',
    'Phóng to': 'Zoom in', 'Tìm trong trang': 'Find in page',
    'Đóng tìm kiếm': 'Close find', 'Về Menu': 'Back to menu',
    'Đóng panel': 'Close panel', 'Panel': 'Panel',
    'Không gian làm việc Muse đa tài khoản': 'Multi-account Muse workspace',
    'Đổi tên': 'Rename', 'Cài đặt tài khoản': 'Account settings',
    'Lịch gửi việc': 'Scheduled tasks', 'Đóng tài khoản': 'Close account',
    'Xoá tài khoản': 'Delete account', 'Tên tài khoản': 'Account name',
    'Tạo & đăng nhập': 'Create & sign in',
        'Xoá tài khoản?': 'Delete account?',
    'Màu avatar': 'Avatar colour', 'Màu': 'Colour',
    'Tự tải file Muse gửi': 'Auto-download files from Muse',
    'Tự tải về máy': 'Download automatically',
    'Tài liệu': 'Documents', 'Ảnh': 'Images', 'Video': 'Video',
    'Âm thanh': 'Audio', 'Chỉ tải file mới': 'New files only',
    'Lịch sử tải': 'Download history',
    'Tự duyệt khi Muse hỏi': 'Auto-approve Muse prompts',
    'Tắt': 'Off', 'Trừ thanh toán': 'Except payments', 'Tất cả': 'All',
    'Duyệt ngầm': 'Silent approval',
    'Ẩn hộp duyệt, không che màn hình': 'Hide the approval prompt',
    'Lịch sử tự duyệt': 'Approval history',
    'lịch đang bật': 'schedules enabled', 'Chưa có lịch': 'No schedules',
    'Chạy nền': 'Background',
    'Giữ tài khoản luôn mở sẵn': 'Keep account ready in background',
    'Lịch sử gửi việc': 'Task history', 'Lịch sử tải file': 'Download history',
    'Nhật ký Đội Muse': 'Team Muse log',
    'Chưa có mục nào.': 'Nothing here yet.',
    'Xoá lịch sử': 'Clear history',
    'đã tự duyệt': 'auto-approved', 'bỏ qua (thanh toán)': 'skipped (payment)',
    'đã gửi': 'sent', 'thất bại': 'failed', 'đã lỡ': 'missed',
    'đã gửi, thiếu file đính kèm': 'sent, attachments missing',
    'chạy bù': 'catch-up',
    'Một lần': 'Once', 'Hằng ngày': 'Daily', 'Theo thứ': 'Weekly',
    'chat mới': 'new chat', 'chat đang mở': 'current chat',
    'chat theo link': 'chat by link', 'file đính kèm': 'attachments',
    'Lần tới:': 'Next:', 'Ngày': 'Date', 'Gửi ngay': 'Send now',
    'Nhân bản': 'Duplicate', 'Lịch sử': 'History',
    'Thêm lịch': 'Add schedule', 'Sửa lịch': 'Edit schedule',
    'gửi việc': 'scheduled task', 'Việc gửi cho Muse': 'Task for Muse',
    'Nội dung việc…': 'Task details…', 'Giờ': 'Time', 'Lặp lại': 'Repeat',
    'Ngày trong tuần': 'Days of week',
    'File/ảnh đính kèm': 'Attachments',
    'Thêm file/ảnh — bấm để chọn, hoặc kéo thả vào đây':
      'Add files/images - click to choose, or drag and drop here',
    'Thêm file/ảnh': 'Add files/images',
    'Thêm file/ảnh — kéo thả hoặc dán vào đây':
      'Add files/images - drag, drop or paste here',
    'Bỏ file': 'Remove file', 'Bỏ file này': 'Remove this file',
    'tổng': 'total', 'Gửi vào': 'Send to', 'Chat mới': 'New chat',
    'Chat đang mở': 'Current chat', 'Link chat': 'Chat link',
    'Hãy nhập việc gửi cho Muse.': 'Enter a task for Muse.',
    'Hãy chọn ít nhất một ngày.': 'Select at least one day.',
    'Hãy chọn ngày gửi.': 'Select a date.',
    'Đã lưu lịch.': 'Schedule saved.',
    'Cài đặt chung': 'General settings', 'Chuyển tài khoản': 'Account switching',
    'Tài khoản giữ mở sẵn': 'Accounts kept ready',
    'Đóng cửa sổ thu xuống khay': 'Close to system tray',
    'Khởi động cùng Windows': 'Start with Windows',
    'Khởi động thu nhỏ xuống khay': 'Start minimized to tray',
    'Tự duyệt': 'Auto-approve', 'Tải file': 'Downloads',
    'Gửi việc': 'Scheduled tasks', 'Đã lưu cài đặt.': 'Settings saved.',
    'Tài khoản Muse không giới hạn': 'Unlimited Muse accounts',
    'Sao lưu': 'Backup', 'Khôi phục': 'Restore',
    'Đặt mật khẩu mã hoá': 'Encrypt with password',
    'Mật khẩu': 'Password', 'Nhập lại mật khẩu': 'Confirm password',
    'Mật khẩu ít nhất 4 ký tự.': 'Password must be at least 4 characters.',
    'Hai lần nhập mật khẩu chưa khớp.': 'Passwords do not match.',
    'Đang sao lưu…': 'Backing up…', 'Đã sao lưu': 'Backup saved:',
    'Sao lưu thất bại:': 'Backup failed:',
    'Nhập mật khẩu': 'Enter password', 'Kiểm tra': 'Verify',
    'Đang kiểm tra file sao lưu…': 'Checking backup file…',
    'Không khôi phục được:': 'Cannot restore:',
    'Khôi phục sao lưu?': 'Restore backup?',
    'tài khoản': 'accounts', 'Khôi phục thất bại:': 'Restore failed:',
    'Trang': 'Page', 'Tải lại trang': 'Reload page',
    'Chưa có tài khoản': 'No account yet', 'Kết nối': 'Connectors',
    'dịch vụ dùng chung': 'shared services',
    'yêu cầu chờ duyệt': 'requests pending',
    'Đội Muse phối hợp': 'Team Muse',
    'quy trình': 'workflows', 'bước Chốt chờ duyệt': 'final steps awaiting approval',
    'Tự động': 'Automation', 'Tự tải file · Tự duyệt': 'Downloads · Auto-approve',
    'Nhật ký': 'Activity log',
    'Tự duyệt · Tải file · Gửi việc · Đội Muse':
      'Approvals · Downloads · Tasks · Team Muse',
    'Dữ liệu': 'Data', 'File đã tải': 'Downloads',
    'Toàn bộ tài khoản + kết nối': 'All accounts + connectors',
    'Quản lý': 'Manage', 'Không giới hạn số lượng': 'Unlimited accounts',
    'Xoá tài khoản đang mở': 'Delete current account',
    'Giới thiệu': 'About', 'Hãy thêm tài khoản trước.': 'Add an account first.',
    'Tự duyệt': 'Approve myself', 'Tài khoản': 'Account',
    'Muse chính duyệt': 'Main approver',
    'Người duyệt yêu cầu': 'Approver',
    'Thêm kết nối': 'Add connector', 'Nhạy cảm': 'Sensitive',
    'Tự nhập…': 'Custom…', 'Tên kết nối': 'Connector name',
    'Duyệt chặt, mặc định 15 phút': 'Strict approval · 15 min default',
    'Đang mở': 'Open', 'Đã kết nối': 'Connected',
    'Chưa kết nối': 'Not connected', 'Đăng nhập': 'Sign in',
    'Bỏ đánh dấu': 'Unmark', 'Đã đăng nhập': 'Mark connected',
    'Sửa URL': 'Edit URL', 'Chưa có kết nối nào.': 'No connectors yet.',
    'Xin quyền vào kết nối': 'Request access',
    'Việc cần làm (vd: kiểm tra repo)': 'Task (e.g. check the repo)',
    '15 phút': '15 minutes', '1 giờ': '1 hour',
    'Phiên làm việc (8 giờ)': 'Work session (8 hours)',
    'Gửi yêu cầu duyệt': 'Send request', 'Chờ duyệt': 'Pending approval',
    'xin vào': 'requests access to', 'phút': 'min',
    'Duyệt': 'Approve', 'Từ chối': 'Deny',
    'Quyền đang còn hạn': 'Active grants', 'Hết hạn': 'Expires',
    'Thu hồi': 'Revoke', 'Nhật ký kết nối': 'Connector log',
    'Chưa có nhật ký nào.': 'No log entries yet.',
    'Đã đặt người duyệt kết nối.': 'Approver updated.',
    'Đã thêm kết nối': 'Connector added:',
    'Bấm Đăng nhập để kết nối 1 lần.': 'Sign in once to connect.',
    'Sửa kết nối': 'Edit connector', 'Tên': 'Name',
    'Xoá kết nối?': 'Delete connector?', 'Xoá hẳn': 'Delete',
    'Đã xoá kết nối': 'Connector deleted:',
    'Hãy thêm kết nối trước.': 'Add a connector first.',
    'Hãy thêm tài khoản Muse trước.': 'Add a Muse account first.',
    'Đã gửi yêu cầu, chờ duyệt trong mục Kết nối.':
      'Request sent. Awaiting approval in Connectors.',
    'Đã duyệt, quyền có thời hạn và thu hồi được.':
      'Approved. Access is time-limited and revocable.',
    'Đã thu hồi quyền.': 'Access revoked.',
    'Sửa quy trình': 'Edit workflow', 'Quy trình mới': 'New workflow',
    'Tên quy trình': 'Workflow name',
    'Việc cần phối hợp…': 'Task to coordinate…',
    'Checklist, mỗi dòng một mục…': 'Checklist, one item per line…',
    'Làm': 'Do', 'Kiểm chéo': 'Cross-check', 'Chốt final': 'Finalize',
    'Số vòng kiểm': 'Review rounds', 'Cách nhau (phút)': 'Interval (minutes)',
    'Chờ duyệt bước Chốt': 'Approve the final step myself',
    'Bước Chốt chỉ bật khi bạn bấm duyệt': 'Final step waits for your approval',
    'Lưu quy trình': 'Save workflow',
    'Đã lưu quy trình phối hợp.': 'Workflow saved.',
    'Quy trình': 'Workflow', 'Chờ duyệt Chốt': 'Awaiting final approval',
    'Duyệt': 'Approve', 'vòng': 'rounds', 'cách nhau': 'every',
    'mục': 'items', 'Chạy gần nhất:': 'Last run:',
    'Chạy ngay': 'Run now', 'Chưa có quy trình nào.': 'No workflows yet.',
    'Thêm quy trình': 'Add workflow', 'Chưa chạy quy trình nào.': 'No runs yet.',
    'Đã xếp': 'Queued', 'lệnh theo thứ tự': 'steps in order',
    'bước Chốt chờ duyệt.': 'final step awaits owner approval.',
    'Xoá quy trình?': 'Delete workflow?',
    'Đã duyệt bước Chốt, lệnh sẽ gửi sau khoảng 1 phút.':
      'Final step approved; it will send in about 1 minute.',
    'chờ duyệt bước Chốt': 'awaiting final approval',
    'Đang gửi việc cho': 'Sending task to',
    'Mở thư mục tải về': 'Open downloads folder',
    'Chưa tải file nào.': 'No downloads yet.', 'tải': 'downloaded',
    'đã gửi việc': 'task sent', 'gửi việc thất bại': 'task failed',
    'lỡ lịch': 'missed schedule', 'đã gửi, thiếu file': 'sent, files missing',
    'Chưa có nhật ký nào.': 'No activity yet.',
    'Tài khoản đang mở': 'Current account',
    'Xoá tài khoản này': 'Delete this account', 'Chung': 'General',
    'Cài đặt': 'Settings', 'Tải về': 'Downloads',
    'Đã sao chép liên kết.': 'Link copied.',
    'Tải file': 'Download',
    'Đã xoá tài khoản': 'Account deleted:',
    'Đã lưu cài đặt': 'Settings saved:',
    'Giao diện': 'Appearance', 'Chế độ sáng/tối': 'Theme',
    'Sáng': 'Light', 'Tối': 'Dark', 'Hệ thống': 'System',
    'Ngôn ngữ': 'Language', 'Tiếng Việt': 'Vietnamese',
    'English': 'English', 'Quay lại (Alt+←)': 'Back (Alt+←)',
    'Tiến (Alt+→)': 'Forward (Alt+→)', 'Tải lại (Ctrl+R)': 'Reload (Ctrl+R)',
    'Bảng điều khiển': 'Dashboard', 'Tìm kiếm nhanh': 'Quick search',
    'Phím tắt': 'Keyboard shortcuts', 'Thu gọn thanh bên': 'Collapse sidebar',
    'Mở rộng thanh bên': 'Expand sidebar', 'Kiểm tra cập nhật': 'Check for updates',
    'Xuất cài đặt': 'Export settings', 'Nhập cài đặt': 'Import settings',
    'Kho lưu trữ GitHub (owner/repo)': 'GitHub repository (owner/repo)',
    'Đang hoạt động': 'Active', 'Đang mở sẵn': 'Ready', 'Chưa mở': 'Not opened',
    'Kết nối đang cấp quyền': 'Active connector grants',
    'Quy trình Đội Muse': 'Team workflows', 'File đã tải gần đây': 'Recent downloads',
    'Chưa có dữ liệu.': 'No data yet.', 'Đóng bảng điều khiển': 'Close dashboard',
    'Gõ để tìm tài khoản, kết nối, chức năng…': 'Search accounts, connectors, actions…',
    'Không tìm thấy kết quả.': 'No results.',
    'Đã xuất cài đặt.': 'Settings exported.', 'Đã nhập cài đặt.': 'Settings imported.',
    'File cài đặt không hợp lệ.': 'Invalid settings file.',
    'Nhập owner/repo để kiểm tra cập nhật.': 'Enter owner/repo to check for updates.',
    'Đang kiểm tra cập nhật…': 'Checking for updates…',
    'Bạn đang dùng bản mới nhất.': 'You are on the latest version.',
    'Có bản mới:': 'Update available:', 'Không kiểm tra được cập nhật.': 'Update check failed.',
    'Chuyển tài khoản tiếp theo': 'Next account',
    'Mở bảng điều khiển': 'Open dashboard', 'Mở menu': 'Open menu',
    'Thêm tài khoản mới': 'Add new account',
  };
  const PATTERNS = [
    [/^(\d+)\/(\d+) lịch đang bật$/, '$1/$2 schedules enabled'],
    [/^(\d+) dịch vụ dùng chung$/, '$1 shared services'],
    [/^(\d+) quy trình$/, '$1 workflows'],
    [/^Chờ duyệt \((\d+)\)$/, 'Pending approval ($1)'],
    [/^(\d+) phút$/, '$1 min'],
    [/^(\d+) vòng · cách nhau (\d+) phút$/, '$1 rounds · every $2 min'],
    [/^Lịch gửi việc — (.+)$/, 'Scheduled tasks — $1'],
    [/^Sửa kết nối — (.+)$/, 'Edit connector — $1'],
    [/^Tài khoản (\d+)$/, 'Account $1'],
  ];
  let lang = 'vi';
  let observer = null;

  function translateText(value) {
    if (!value || !value.trim()) return value;
    const lead = value.match(/^\s*/)[0];
    const trail = value.match(/\s*$/)[0];
    const core = value.trim();
    if (EN[core]) return lead + EN[core] + trail;
    for (const [re, rep] of PATTERNS) {
      if (re.test(core)) return lead + core.replace(re, rep) + trail;
    }
    // Longest-first phrase replacement for composed strings.
    let out = core;
    const keys = Object.keys(EN).filter((k) => k.length > 3 && out.includes(k))
      .sort((a, b) => b.length - a.length);
    for (const k of keys) out = out.split(k).join(EN[k]);
    return lead + out + trail;
  }

  function apply(root) {
    if (lang !== 'en' || !root) return;
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    const nodes = [];
    while (walker.nextNode()) nodes.push(walker.currentNode);
    for (const n of nodes) {
      const parent = n.parentElement;
      if (!parent || parent.closest('script,style,textarea')) continue;
      const next = translateText(n.nodeValue);
      if (next !== n.nodeValue) n.nodeValue = next;
    }
    const els = root.querySelectorAll ? root.querySelectorAll('[title],[placeholder],[aria-label]') : [];
    els.forEach((el) => {
      for (const attr of ['title', 'placeholder', 'aria-label']) {
        const v = el.getAttribute(attr);
        if (v) el.setAttribute(attr, translateText(v));
      }
    });
  }

  function setLanguage(next) {
    lang = next === 'en' ? 'en' : 'vi';
    document.documentElement.lang = lang;
    if (observer) observer.disconnect();
    if (lang === 'en') {
      apply(document.body);
      observer = new MutationObserver(() => {
        observer.disconnect();
        apply(document.body);
        observer.observe(document.body, { childList: true, subtree: true, characterData: true });
      });
      observer.observe(document.body, { childList: true, subtree: true, characterData: true });
    }
  }

  window.MuseI18n = { setLanguage, getLanguage: () => lang, translateText };
})();
