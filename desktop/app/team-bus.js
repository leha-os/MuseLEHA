'use strict';
/* Copyright 2026 Le Ha. SPDX-License-Identifier: Apache-2.0 */
/**
 * Team fast-bus pure logic: workspace layout, pipeline step sequence,
 * file ownership and transfer records. The main process owns the
 * actual file copies and composer attachment; transfers move
 * account-to-account in-app immediately, the workspace folder is
 * silent storage/audit only.
 */
const STAGES = ['input', 'output', 'review', 'final'];
const STEP_STAGE = { lam: 'output', kiem: 'review', chot: 'final' };
const ROLE_LABELS = { lam: 'Làm', kiem: 'Kiểm chéo', chot: 'Chốt final' };

function safeFolderName(name, id) {
  const base = String(name || 'workflow')
    .replace(/đ/g,'d').replace(/Đ/g,'D').normalize('NFD').replace(/[\u0300-\u036f]/g, '')
    .replace(/[^a-zA-Z0-9 _-]+/g, '').trim().replace(/\s+/g, '-')
    .slice(0, 60) || 'workflow';
  return base + '-' + String(id || '').replace(/[^a-zA-Z0-9_-]/g, '').slice(-8);
}

/** Ordered pipeline: Làm/Kiểm per round, then Chốt. */
function pipelineSteps(rounds) {
  const n = Math.max(1, Math.min(5, Math.round(Number(rounds) || 2)));
  const steps = [];
  for (let round = 1; round <= n; round++) {
    steps.push({ step: 'lam', round });
    steps.push({ step: 'kiem', round });
  }
  steps.push({ step: 'chot', round: n });
  return steps;
}

/** Which collected files are attached when a step is sent. */
function filesForStep(step, round, files) {
  const f = files || {};
  const pick = (...stages) => stages.flatMap((s) => f[s] || []);
  if (step === 'lam') return round > 1 ? pick('input', 'output', 'review') : pick('input');
  if (step === 'kiem') return pick('input', 'output');
  return pick('input', 'output', 'review');
}

function ownershipLines(value) {
  const lines = Array.isArray(value) ? value : String(value || '').split('\n');
  return lines.map((s) => String(s).trim().replace(/^[-*•\d.)\s]+/, ''))
    .filter(Boolean).slice(0, 100);
}

function ownershipText(workflow) {
  const own = workflow.ownership || {};
  const parts = [];
  for (const role of ['lam', 'kiem', 'chot']) {
    const lines = ownershipLines(own[role]);
    if (lines.length) {
      parts.push(ROLE_LABELS[role] + ' phụ trách:\n' +
        lines.map((l) => '- ' + l).join('\n'));
    }
  }
  return parts.length ? 'Phân chia file/module:\n' + parts.join('\n') : '';
}

/** Merge checklist appended to the final step when ownership is split. */
function mergeChecklist(workflow) {
  const own = workflow.ownership || {};
  const all = ['lam', 'kiem', 'chot'].flatMap((r) => ownershipLines(own[r]));
  if (!all.length) return '';
  return 'Checklist ghép nối (merge):\n' +
    all.map((l, i) => (i + 1) + '. ' + l + ' — đã ghép, không trùng/thiếu').join('\n');
}

function dedupeFiles(files) {
  const seen = new Set();
  const out = [];
  for (const f of files || []) {
    const key = (f.hash || '') + '|' + (f.name || '') + '|' + (f.size || 0);
    if (seen.has(key)) continue;
    seen.add(key);
    out.push(f);
  }
  return out;
}

module.exports = {
  STAGES, STEP_STAGE, ROLE_LABELS, safeFolderName, pipelineSteps,
  filesForStep, ownershipLines, ownershipText, mergeChecklist, dedupeFiles,
};
