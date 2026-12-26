'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Built-in Đội Muse workflow templates (1.9.7): six automatic,
 * token-optimizing workflows based on Ha's habits, sent by Muse
 * Main. Pure logic shared by renderer and tests.
 *
 * Router rule: propose() only PROPOSES account assignment from
 * stored token/Off state. It never assigns work: instantiate()
 * leaves roles empty until Ha taps to confirm the proposal (or
 * picks roles herself), and nothing here sends, publishes,
 * pays or deletes.
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.WorkflowTemplates = api;
})(typeof self !== 'undefined' ? self : this, function () {
  const STATUSES = [
    { id: 'cho-duyet', label: 'Chờ duyệt' },
    { id: 'dang-lam', label: 'Đang làm' },
    { id: 'cho-kiem-cheo', label: 'Chờ kiểm chéo' },
    { id: 'cho-chi-chot', label: 'Chờ chị chốt' },
    { id: 'hoan-tat', label: 'Hoàn tất' },
    { id: 'tam-dung', label: 'Tạm dừng' },
  ];
  const statusLabel = (id) =>
    (STATUSES.find((s) => s.id === id) || STATUSES[0]).label;

  const REPORT = 'Báo cáo ba mục: đã làm; chưa làm cần chốt; ' +
    'tạm dừng chờ thông báo — kèm link, hash, số đo, test.';
  const TEMPLATES = [
    {
      id: 'brief-mot-luot',
      name: 'Brief một lượt tới final',
      trigger: 'Chị giao việc mới hoặc nói gửi qua Muse khác làm.',
      steps: [
        'Main gom yêu cầu nguyên văn, phạm vi, giới hạn, nền/source/hash, tiêu chí nghiệm thu thành một brief duy nhất.',
        'Router đề xuất Muse/tài khoản thực thi theo token còn, Off, chuyên môn, việc đang chạy; chị bấm mới giao.',
        'Muse thực thi xác nhận ngắn: đã nhận, số phiên bản, nền, điểm chặn nếu có.',
        'Bổ sung mới đánh số, gộp vào brief sống; chỉ xác nhận phần thay đổi.',
        'Bàn giao source/patch/file, SHA256, test, ảnh/số đo, phần chưa test; Main kiểm chéo độc lập.',
        'Chị duyệt final/up thì mới publish; gửi chị link đầy đủ mở trình duyệt ngoài.',
      ],
      tokenSaving: 'Brief là gói ngữ cảnh duy nhất; các lượt sau chỉ gửi delta, hash và kết quả, không gửi lại lịch sử chat dài.',
      stop: 'Dừng khi thiếu quyết định của chị, nền lệch, test fail hoặc cần quyền ngoài phạm vi; báo đúng điểm chặn và lựa chọn cần chốt.',
      task: 'Làm theo brief sống một lượt tới final: một brief, một số phiên bản, một đầu mối; bổ sung gộp vào cùng brief.',
      checklist: ['Brief duy nhất, đủ phạm vi/giới hạn/nền/hash/tiêu chí nghiệm thu',
        'Bàn giao kèm SHA256, test, phần chưa test', REPORT],
    },
    {
      id: 'gom-bo-sung',
      name: 'Gom bổ sung theo phiên bản',
      trigger: 'Chị gửi ảnh, nhận xét ngắn, lỗi mới hoặc ý tưởng trong lúc bản đang làm.',
      steps: [
        'Main phân loại ngay: sửa trong bản hiện tại, ghi note bản sau, hay cần chị chốt phạm vi.',
        'Sửa trong bản hiện tại: một tin bổ sung có tiêu đề phiên bản, nguyên văn yêu cầu, nguyên nhân đã rà, yêu cầu nghiệm thu.',
        'Muse thực thi xác nhận đã gộp, không mở phiên bản mới, không đổi số bản.',
        'Nhận xét có thể thay giới hạn cũ: hỏi chị một câu chốt phạm vi trước khi triển khai.',
        'Cuối đợt đối chiếu danh sách bổ sung với bàn giao, từng mục đạt/chưa đạt.',
      ],
      tokenSaving: 'Mỗi bổ sung chỉ chứa delta và bằng chứng cần thiết; không nhắc lại brief gốc.',
      stop: 'Chỉ báo chị khi bổ sung làm đổi phạm vi, số phiên bản, thời gian hoặc cần quyết định.',
      task: 'Gom mọi bổ sung vào phiên bản đang làm, không mở việc rời, không đổi số bản.',
      checklist: ['Bổ sung phân loại rõ: bản này/bản sau/cần chốt',
        'Từng bổ sung đối chiếu đạt/chưa đạt cuối đợt', REPORT],
    },
    {
      id: 'anh-loi-brief-sua',
      name: 'Ảnh lỗi thành brief sửa',
      trigger: 'Chị gửi ảnh chụp màn hình kèm nhận xét ngắn.',
      steps: [
        'Main đọc ảnh: màn hình, trạng thái tài khoản/phiên bản, lỗi nhìn thấy.',
        'Đối chiếu source/log/token state tìm nguyên nhân, không chỉ mô tả lại ảnh.',
        'Viết yêu cầu sửa theo hành vi mong muốn và cách test lại đúng cảnh trong ảnh.',
        'Muse thực thi sửa, chụp lại cùng màn/cùng trạng thái, kèm số đo trước/sau.',
        'Main kiểm ảnh thật và logic liên quan, gồm trường hợp biên cùng nguyên nhân.',
      ],
      tokenSaving: 'Một ảnh đi kèm một gói nguyên nhân + nghiệm thu; không hỏi chị mô tả lại điều đã thấy trong ảnh.',
      stop: 'Ảnh chưa đủ xác định tài khoản/phiên bản/trạng thái thì hỏi đúng một thông tin thiếu.',
      task: 'Từ ảnh lỗi: tìm nguyên nhân trong source/log, sửa, chụp lại cùng cảnh kèm số đo trước/sau.',
      checklist: ['Nguyên nhân từ source/log, không chỉ mô tả ảnh',
        'Ảnh chụp lại cùng màn/trạng thái, số đo trước/sau', REPORT],
    },
    {
      id: 'dieu-phoi-token',
      name: 'Điều phối theo token',
      trigger: 'Trước mỗi việc mới, việc nặng, kiểm chéo hoặc khi badge token đổi.',
      steps: [
        'Đọc badge đã lưu ngay: ưu tiên token bổ sung/vô hạn còn nhiều, hạn mức tuần còn cao, tài khoản rảnh, đúng chuyên môn.',
        'Tránh tài khoản Off, 0% cả hai chỉ số, đang streaming hoặc vừa fail token scan.',
        'Việc ngắn dùng mức suy luận nhẹ; rà code/kiến trúc/kiểm chéo final dùng mức sâu hơn, giới hạn phạm vi file/log.',
        'Việc dài chia gói khám phá/triển khai/kiểm chéo; mỗi gói kết thúc bằng tóm tắt trạng thái ngắn.',
        'Tài khoản sắp hết token: bàn giao trạng thái trước khi cạn (đã làm, file/hash, test, bước tiếp, điểm chặn).',
      ],
      tokenSaving: 'Chọn đúng tài khoản ngay từ đầu, đọc token nhẹ, cache action-id/source hash, không poll/quét sâu, không retry 20 giây cho việc nền, dừng khi bằng chứng đủ.',
      stop: 'Không tự chuyển việc nhạy cảm sang tài khoản khác nếu đổi người giữ dữ liệu/quyền; báo chị khi mọi tài khoản phù hợp đều thấp/Off.',
      task: 'Điều phối việc theo token: bổ sung/vô hạn trước, tuần sau; tránh Off/0%/đang streaming.',
      checklist: ['Tài khoản được chọn còn token, không Off, không 0% cả hai chỉ số',
        'Đọc token nhẹ, không quét sâu/retry thừa', REPORT],
    },
    {
      id: 'kiem-cheo-bang-chung',
      name: 'Kiểm chéo/bàn giao chuẩn bằng chứng',
      trigger: 'Muse thực thi báo làm xong hoặc gửi file/link.',
      steps: [
        'Kiểm hash, số phiên bản, nền source và danh sách file trước khi mở sâu.',
        'Chạy test độc lập theo tiêu chí nghiệm thu; kiểm Desktop/Phone, sáng/tối, vai trò/tài khoản liên quan.',
        'Đối chiếu từng yêu cầu trong brief sống: đạt/chưa đạt/chưa test.',
        'Đạt thì chuẩn bị gói publish, chỉ up khi có duyệt up rõ.',
        'Báo chị ba mục kèm link đầy đủ, hash, assets và giới hạn còn lại.',
      ],
      tokenSaving: 'Kiểm theo checklist và delta file, không đọc lại toàn bộ source nếu hash/diff đã khoanh vùng thay đổi.',
      stop: 'Test fail hoặc thiếu bằng chứng thì trả lại đúng mục fail, không yêu cầu làm lại toàn bộ.',
      task: 'Kiểm chéo độc lập theo brief sống và bàn giao chuẩn bằng chứng.',
      checklist: ['Hash/phiên bản/nền/danh sách file khớp',
        'Test độc lập theo tiêu chí nghiệm thu', REPORT],
    },
    {
      id: 'theo-doi-diem-chan',
      name: 'Theo dõi điểm chặn duyệt',
      trigger: 'Việc chờ chị hoặc người giao việc của Muse thực thi duyệt.',
      steps: [
        'Ghi rõ ai duyệt, duyệt điều gì, brief/phiên bản nào, việc nào chưa được bắt đầu.',
        'Các Muse chỉ xác nhận trạng thái một lần; không nhắn nhắc lặp, không lấy xác nhận phía này thay duyệt phía kia.',
        'Được duyệt: Muse thực thi báo "đã bắt đầu" kèm nền/hash; Main cập nhật chị một lần.',
        'Điểm chặn kéo dài hoặc đổi kế hoạch: báo chị ngắn gọn kèm lựa chọn xử lý.',
      ],
      tokenSaving: 'Một bản ghi trạng thái dùng chung thay cho chuỗi tin hỏi/đáp lặp lại.',
      stop: 'Không triển khai phần cần duyệt khi chưa có duyệt; phần chuẩn bị không đổi phạm vi chỉ làm nếu đã được phép rõ.',
      task: 'Theo dõi điểm chặn duyệt: ai duyệt, duyệt gì, việc nào chưa bắt đầu; không nhắc lặp.',
      checklist: ['Điểm chặn ghi rõ người duyệt/nội dung/phiên bản',
        'Chưa duyệt thì chưa triển khai phần cần duyệt', REPORT],
    },
  ];
  const templateById = (id) => TEMPLATES.find((t) => t.id === id) || null;

  const pct = (v) => {
    const n = Number(v);
    return Number.isFinite(n) && n >= 0 ? Math.min(100, Math.round(n)) : -1;
  };
  const weeklyOf = (a) => pct(a.tokenWeeklyPercent != null
    ? a.tokenWeeklyPercent : a.tokenPercent);
  const additionalOf = (a) => pct(a.tokenAdditionalPercent);
  /** Eligible = created, not Off, not 0% on both meters. An
   *  unknown meter is not treated as 0%. */
  function eligible(a) {
    if (!a || !a.created || a.off || a.sleepMode) return false;
    const w = weeklyOf(a); const add = additionalOf(a);
    if (a.tokenAdditionalUnlimited) return true;
    if (add > 0 || w > 0) return true;
    return w < 0 && add < 0; // never read: unknown, not dead
  }
  function score(a) {
    const w = weeklyOf(a); const add = additionalOf(a);
    let s = 0;
    if (a.tokenAdditionalUnlimited) s += 100000;
    if (add > 0) s += 1000 + add * 10;
    if (w > 0) s += w;
    if (w < 0 && add < 0 && !a.tokenAdditionalUnlimited) s += 1;
    if (!a.active && !a.warm) s += 5; // idle preferred
    if (a.streaming || a.working) s -= 500;
    return s;
  }
  function reasonOf(a) {
    const w = weeklyOf(a); const add = additionalOf(a);
    const parts = [];
    if (add >= 0 || a.tokenAdditionalUnlimited) {
      parts.push('token bổ sung ' + (add >= 0 ? add + '%' : '∞')
        + (a.tokenAdditionalUnlimited ? ' · vô hạn' : ''));
    }
    if (w >= 0) parts.push('hạn mức tuần ' + w + '%');
    if (!parts.length) parts.push('token chưa đọc');
    if (!a.active && !a.warm) parts.push('đang rảnh');
    return parts.join(' · ');
  }
  /**
   * Router proposal ONLY: ranked eligible accounts mapped to
   * Làm/Kiểm chéo/Chốt final. autoAssign is always false — Ha
   * taps to assign; excluded accounts carry the reason (Off/0%).
   */
  function propose(accounts) {
    const list = (Array.isArray(accounts) ? accounts : [])
      .filter((a) => a && a.created);
    const ranked = list.filter(eligible)
      .slice().sort((x, y) => score(y) - score(x) || x.slot - y.slot);
    const roles = ['lam', 'kiem', 'chot'];
    const proposals = roles.map((role, i) => {
      const a = ranked[Math.min(i, ranked.length - 1)];
      return a ? { role, slot: a.slot,
        name: a.name || ('Tài khoản ' + a.slot),
        reason: reasonOf(a),
        additional: additionalOf(a),
        additionalUnlimited: !!a.tokenAdditionalUnlimited,
        weekly: weeklyOf(a), off: false } : null;
    }).filter(Boolean);
    const excluded = list.filter((a) => !eligible(a)).map((a) => ({
      slot: a.slot, name: a.name || ('Tài khoản ' + a.slot),
      reason: (a.off || a.sleepMode) ? 'Ngủ đông — tắt nền, vẫn đăng nhập'
        : '0% cả hai chỉ số token',
      additional: additionalOf(a),
      additionalUnlimited: !!a.tokenAdditionalUnlimited,
      weekly: weeklyOf(a), off: !!a.off,
    }));
    return { autoAssign: false, needsHaTap: true, proposals, excluded };
  }
  /**
   * Workflow input for a template. Roles stay EMPTY unless Ha
   * confirmed them (confirmedRoles from her tap on the router
   * proposal, or her own picks) — no auto-assign path exists.
   */
  function instantiate(id, confirmedRoles) {
    const t = templateById(id);
    if (!t) return null;
    const r = confirmedRoles || {};
    return {
      name: t.name,
      task: t.task + '\n\nKích hoạt: ' + t.trigger +
        '\nCác bước:\n' + t.steps.map((s, i) => (i + 1) + '. ' + s).join('\n') +
        '\nTiết kiệm token: ' + t.tokenSaving +
        '\nĐiểm dừng/báo cáo: ' + t.stop,
      checklist: t.checklist.join('\n'),
      roles: { lam: Number(r.lam) || 0, kiem: Number(r.kiem) || 0,
        chot: Number(r.chot) || 0 },
      rounds: 2, intervalMinutes: 5, haGate: true,
      templateId: t.id, status: 'cho-duyet',
    };
  }
  return { TEMPLATES, STATUSES, statusLabel, templateById,
    eligible, propose, instantiate };
});
