'use strict';
/**
 * Team coordination workflows for MuseLEHA Desktop.
 * Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0
 *
 * A workflow assigns three roles to three accounts: do the work,
 * cross-check it against a checklist, then produce the final version.
 * Running a workflow creates a sequence of scheduled order jobs (the
 * existing scheduler sends each prompt at its time). The desktop app
 * cannot read Muse replies, so it never claims a check passed: the
 * cross-check prompt demands a verdict, later rounds tell the worker
 * to fix what the checker reported, and an optional owner gate keeps
 * the final step disabled until you approve it.
 */

const ROLE_LABELS = { lam: 'Làm', kiem: 'Kiểm chéo', chot: 'Chốt final' };

function clampRounds(rounds) {
  const n = Math.round(Number(rounds) || 2);
  return Math.max(1, Math.min(5, n));
}

function clampInterval(minutes) {
  const n = Math.round(Number(minutes) || 10);
  return Math.max(1, Math.min(240, n));
}

function checklistItems(value) {
  const lines = Array.isArray(value) ? value : String(value || '').split('\n');
  return lines.map((s) => String(s).trim().replace(/^[-*•\d.)\s]+/, ''))
    .filter(Boolean).slice(0, 50);
}

/** Validate and normalize a workflow coming from the UI. */
function normalizeWorkflow(input, now, rand) {
  const w = input || {};
  const task = String(w.task || '').trim();
  const roles = {
    lam: Number((w.roles || {}).lam) || 0,
    kiem: Number((w.roles || {}).kiem) || 0,
    chot: Number((w.roles || {}).chot) || 0,
  };
  if (!task) return { ok: false, error: 'Hãy nhập việc cần phối hợp.' };
  if (!roles.lam || !roles.kiem || !roles.chot) {
    return { ok: false, error: 'Hãy chọn đủ 3 vai: Làm, Kiểm chéo, Chốt final.' };
  }
  return {
    ok: true,
    workflow: {
      id: w.id || 'wf' + String(rand || Math.random().toString(36).slice(2, 10)),
      name: String(w.name || '').trim() || task.slice(0, 60),
      task: task.slice(0, 8000),
      checklist: checklistItems(w.checklist),
      roles,
      rounds: clampRounds(w.rounds),
      inputFiles: (Array.isArray(w.inputFiles) ? w.inputFiles : []).slice(0, 50)
        .map((f) => ({ name: String(f.name || ''), path: String(f.path || ''),
          size: Number(f.size) || 0 })).filter((f) => f.path),
      ownership: {
        lam: String((w.ownership || {}).lam || '').slice(0, 4000),
        kiem: String((w.ownership || {}).kiem || '').slice(0, 4000),
        chot: String((w.ownership || {}).chot || '').slice(0, 4000),
      },
      haGate: w.haGate !== false,
      templateId: String(w.templateId || '').slice(0, 60),
      status: String(w.status || '').slice(0, 40),
      intervalMinutes: clampInterval(w.intervalMinutes),
      createdAt: w.createdAt || now || Date.now(),
      updatedAt: now || Date.now(),
      lastRunAt: w.lastRunAt || 0,
    },
  };
}

function checklistText(workflow) {
  if (!workflow.checklist.length) return '(chưa có checklist — tự kiểm tra tính đúng, đủ và rõ ràng)';
  return workflow.checklist.map((c, i) => (i + 1) + '. ' + c).join('\n');
}

function stepPrompt(workflow, step, round) {
  const head = '[Đội Muse phối hợp · ' + workflow.name + ']\n';
  const task = 'Việc:\n' + workflow.task + '\n\nChecklist:\n' + checklistText(workflow) + '\n' +
    'File đính kèm trong tin nhắn này là dữ liệu chuyển trực tiếp từ bước trước; hãy dùng đúng các file đó. ' +
    'Khi xong, hãy xuất kết quả thành file tải về được (file/code/tài liệu) để hệ thống chuyển ngay cho bước tiếp theo.\n';
  if (step === 'lam') {
    return head + 'Bước LÀM' + (round > 1 ? ' (vòng ' + round + ' — sửa theo lỗi Kiểm chéo đã chỉ ra ở vòng trước, nếu bạn không thấy lỗi đó hãy nói rõ)' : '') +
      '\n' + task +
      '\nLàm xong hãy trình bày kết quả đầy đủ để Muse Kiểm chéo đối chiếu từng mục checklist.';
  }
  if (step === 'kiem') {
    return head + 'Bước KIỂM CHÉO (vòng ' + round + '/' + workflow.rounds + ')\n' + task +
      '\nĐối chiếu kết quả của bước Làm với từng mục checklist. Chỉ rõ mục nào đạt, mục nào chưa và lỗi cụ thể.' +
      '\nKết thúc bằng đúng một dòng: "KẾT LUẬN: ĐẠT" hoặc "KẾT LUẬN: CHƯA ĐẠT".';
  }
  return head + 'Bước CHỐT FINAL\n' + task +
    '\nTổng hợp bản final từ kết quả Làm và các vòng Kiểm chéo. Nếu còn lỗi chưa sửa được, liệt kê rõ ở cuối.' +
    (workflow.haGate ? '\nBản final này chờ duyệt trước khi dùng chính thức.' : '');
}

function pad(n) { return String(n).padStart(2, '0'); }

function jobAt(workflow, step, round, when, enabled, rand) {
  return {
    id: 'job' + String(rand || Math.random().toString(36).slice(2, 10)),
    slot: workflow.roles[step],
    prompt: stepPrompt(workflow, step, round),
    time: pad(when.getHours()) + ':' + pad(when.getMinutes()),
    repeat: 'once',
    days: [],
    date: when.getFullYear() + '-' + pad(when.getMonth() + 1) + '-' + pad(when.getDate()),
    target: 'new',
    url: '',
    attachments: [],
    enabled: !!enabled,
    createdAt: Date.now(),
    workflowId: workflow.id,
    workflowName: workflow.name,
    workflowStep: step,
    workflowRound: round,
    gate: step === 'chot' && workflow.haGate && !enabled ? 'ha' : '',
  };
}

/**
 * Build the ordered job sequence for one run. Steps are staggered by
 * the workflow interval starting one minute from `start`. With the
 * owner gate on, the final step is created disabled.
 */
function buildOrderJobs(workflow, start, randFn) {
  const rand = typeof randFn === 'function'
    ? randFn : () => Math.random().toString(36).slice(2, 10);
  const jobs = [];
  let offset = 1;
  const at = () => new Date((start || new Date()).getTime() + offset * 60000);
  for (let round = 1; round <= workflow.rounds; round++) {
    jobs.push(jobAt(workflow, 'lam', round, at(), true, rand()));
    offset += workflow.intervalMinutes;
    jobs.push(jobAt(workflow, 'kiem', round, at(), true, rand()));
    offset += workflow.intervalMinutes;
  }
  jobs.push(jobAt(workflow, 'chot', workflow.rounds, at(), !workflow.haGate, rand()));
  return jobs;
}

module.exports = {
  ROLE_LABELS, clampRounds, clampInterval, checklistItems,
  normalizeWorkflow, stepPrompt, buildOrderJobs,
};
