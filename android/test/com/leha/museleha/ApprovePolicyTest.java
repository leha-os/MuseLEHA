package com.leha.museleha;

/** JVM tests: auto-approve only when enabled per account (default off);
 *  payment/purchase and irreversible prompts always stay visible. */
public final class ApprovePolicyTest {
    private static int passed = 0;
    private static void eq(String label, Object expected, Object actual) {
        if (!String.valueOf(expected).equals(String.valueOf(actual))) {
            throw new AssertionError(label + ": expected <" + expected
                    + "> but got <" + actual + ">");
        }
        passed++; System.out.println("PASS " + label + " -> " + actual);
    }
    public static void main(String[] args) {
        eq("default-off", false, ApprovePolicy.enabled(0, false));
        eq("silent-alone-off", false, ApprovePolicy.enabled(0, true));
        eq("mode-on", true, ApprovePolicy.enabled(1, false));
        eq("silent-on", true, ApprovePolicy.silentEnabled(1, true));
        eq("silent-needs-mode", false, ApprovePolicy.silentEnabled(0, true));
        eq("normal-may-approve", true,
                ApprovePolicy.mayAutoApprove(1, true,
                        "Muse muốn chạy lệnh này?"));
        eq("off-never-approves", false,
                ApprovePolicy.mayAutoApprove(0, false,
                        "Muse muốn chạy lệnh này?"));
        eq("payment-visible", false,
                ApprovePolicy.mayAutoApprove(1, true,
                        "Thanh toán gói Pro 200.000₫ để tiếp tục?"));
        eq("payment-visible-mode2", false,
                ApprovePolicy.mayAutoApprove(2, true,
                        "Confirm purchase at checkout, $20"));
        eq("irreversible-visible", false,
                ApprovePolicy.mayAutoApprove(1, true,
                        "Xóa vĩnh viễn toàn bộ dữ liệu, không thể hoàn tác?"));
        eq("irreversible-en", false,
                ApprovePolicy.mayAutoApprove(1, true,
                        "Permanently delete this workspace? This cannot be undone."));
        eq("plain-delete-ok", true,
                ApprovePolicy.mayAutoApprove(1, true,
                        "Muse muốn xóa tệp tạm này?"));
        System.out.println("ApprovePolicyTest: " + passed + "/" + passed
                + " PASS");
    }
}
