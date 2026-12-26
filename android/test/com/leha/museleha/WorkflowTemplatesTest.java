package com.leha.museleha;

import java.util.Arrays;
import java.util.List;

/** JVM tests for built-in workflow templates + router.
 *  javac WorkflowTemplates.java WorkflowTemplatesTest.java */
public final class WorkflowTemplatesTest {
    private static int passed = 0;

    private static void eq(String label, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(label + ": expected <" + expected
                    + "> but got <" + actual + ">");
        }
        passed++;
        System.out.println("PASS " + label + " -> " + actual);
    }

    private static WorkflowTemplates.AccountInfo acc(int slot, boolean off,
            int weekly, int additional, boolean unlimited) {
        return new WorkflowTemplates.AccountInfo(slot, "A" + slot, true,
                off, false, weekly, additional, unlimited);
    }

    public static void main(String[] args) {
        eq("template-count", 6, WorkflowTemplates.TEMPLATES.size());
        eq("template-1", "Brief một lượt tới final",
                WorkflowTemplates.TEMPLATES.get(0).name);
        eq("template-6", "Theo dõi điểm chặn duyệt",
                WorkflowTemplates.TEMPLATES.get(5).name);
        for (WorkflowTemplates.Template t : WorkflowTemplates.TEMPLATES) {
            eq("template-fields-" + t.id, true,
                    !t.trigger.isEmpty() && t.steps.size() >= 4
                            && !t.tokenSaving.isEmpty() && !t.stop.isEmpty()
                            && t.taskText().contains("Tiết kiệm token"));
        }
        eq("status-label", "Chờ chị chốt",
                WorkflowTemplates.statusLabel("cho-chi-chot"));

        List<WorkflowTemplates.AccountInfo> accounts = Arrays.asList(
                acc(1, true, 0, -1, true),       // Off, even unlimited
                acc(2, false, 0, 0, false),      // 0% both
                acc(3, false, 97, -1, false),    // weekly only
                acc(4, false, 0, -1, true),      // infinite additional
                acc(5, false, 0, 80, false));    // additional 80%
        WorkflowTemplates.RouterResult r =
                WorkflowTemplates.propose(accounts);
        eq("router-no-auto-assign", false, r.autoAssign);
        eq("router-needs-ha-tap", true, r.needsHaTap);
        eq("router-order", "4,5,3",
                r.proposals.get(0).account.slot + ","
                        + r.proposals.get(1).account.slot + ","
                        + r.proposals.get(2).account.slot);
        eq("router-excluded", 2, r.excluded.size());
        eq("router-excluded-off", 1, r.excluded.get(0).account.slot);
        eq("token-line-additional-first",
                "Token bổ sung còn 80% · Hạn mức tuần còn 0%",
                WorkflowTemplates.tokenLine(accounts.get(4)));
        eq("unknown-not-dead", true,
                WorkflowTemplates.eligible(acc(9, false, -1, -1, false)));
        eq("none-eligible", 0, WorkflowTemplates.propose(
                Arrays.asList(acc(1, true, 90, 90, false)))
                .proposals.size());
        System.out.println("WorkflowTemplatesTest: " + passed + " PASS");
    }
}
