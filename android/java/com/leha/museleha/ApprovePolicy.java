package com.leha.museleha;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Pure-Java auto-approve policy (JVM-testable), shared by the native
 * JS-confirm handler and the bridge log/chip gate. The in-page script
 * carries the same keyword sets; keep them in sync.
 *
 * Rules: auto-approve only when the user enabled it for that account
 * (approveMode != 0, default off; silentApprove additionally hides the
 * prompt before the click). Payment /
 * purchase and irreversible prompts are NEVER auto-approved or hidden,
 * whatever the mode — they stay visible for the user.
 */
public final class ApprovePolicy {
    private ApprovePolicy() {}

    // 1.9.7 narrow: payment ACTION or card fields. Bare price/
    // subscription/billing/invoice/amount words no longer block.
    private static final Pattern PAYMENT = Pattern.compile(
            "thanh toán|mua hàng|mua ngay|trả phí|trả tiền|gia hạn( gói)?"
            + "|đăng ký gói|nâng cấp gói|phí dịch vụ|payment|purchase"
            + "|checkout|pay now|buy now|complete (the )?(payment|purchase|order)"
            + "|place (the )?order|đặt hàng|card number|credit card"
            + "|thẻ tín dụng|số thẻ|card details|thông tin thẻ"
            + "|(pay|purchase|buy|thanh toán|mua|trả)[^.]{0,60}"
            + "(\\$\\s?\\d|\\d[\\d.,]*\\s?(₫|vnd|usd))",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern IRREVERSIBLE = Pattern.compile(
            "irreversible|cannot be undone|can'?t be undone"
            + "|permanently delete|delete permanently|delete forever"
            + "|erase all|wipe (all|the)|format (the )?(disk|drive)"
            + "|không thể hoàn tác|không thể khôi phục|xóa vĩnh viễn"
            + "|xoá vĩnh viễn|xóa toàn bộ dữ liệu|xoá toàn bộ dữ liệu",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Enabled for this account only; default off in Store. */
    public static boolean enabled(int approveMode, boolean silentApprove) {
        return approveMode != 0;
    }

    /** Hide-the-prompt variant, also per account and default off. */
    public static boolean silentEnabled(int approveMode,
                                        boolean silentApprove) {
        return approveMode != 0 && silentApprove;
    }

    public static boolean isPayment(String text) {
        return text != null && PAYMENT.matcher(text).find();
    }

    public static boolean isIrreversible(String text) {
        return text != null && IRREVERSIBLE.matcher(text).find();
    }

    /** Prompts that must stay visible and be decided by the user. */
    public static boolean mustStayVisible(String text) {
        return isPayment(text) || isIrreversible(text);
    }

    /** May this prompt be auto-approved under the account's setting? */
    public static boolean mayAutoApprove(int approveMode,
                                         boolean silentApprove, String text) {
        return enabled(approveMode, silentApprove) && !mustStayVisible(text);
    }

    static String norm(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim()
                .toLowerCase(Locale.ROOT);
    }
}
