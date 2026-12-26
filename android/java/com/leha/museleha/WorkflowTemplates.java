package com.leha.museleha;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Built-in Đội Muse workflow templates (1.9.7): six automatic,
 * token-optimizing workflows based on Ha's habits, sent by Muse
 * Main. Pure logic, no Android imports, JVM-testable like
 * TeamEngine.
 *
 * Router rule: {@link #propose} only PROPOSES account assignment
 * from stored token/Off state. It never assigns work: roles are
 * filled only when Ha taps to confirm the proposal (or picks
 * roles herself), and nothing here sends, publishes, pays or
 * deletes.
 */
public final class WorkflowTemplates {
    private WorkflowTemplates() {}

    public static final String[] STATUS_IDS = {
            "cho-duyet", "dang-lam", "cho-kiem-cheo",
            "cho-chi-chot", "hoan-tat", "tam-dung"};
    public static final String[] STATUS_LABELS = {
            "Chờ duyệt", "Đang làm", "Chờ kiểm chéo",
            "Chờ chị chốt", "Hoàn tất", "Tạm dừng"};

    public static String statusLabel(String id) {
        for (int i = 0; i < STATUS_IDS.length; i++) {
            if (STATUS_IDS[i].equals(id)) return STATUS_LABELS[i];
        }
        return STATUS_LABELS[0];
    }

    public static final class Template {
        public final String id;
        public final String name;
        public final String trigger;
        public final List<String> steps;
        public final String tokenSaving;
        public final String stop;
        public final String task;
        public final List<String> checklist;

        Template(String id, String name, String trigger, String[] steps,
                 String tokenSaving, String stop, String task,
                 String[] checklist) {
            this.id = id;
            this.name = name;
            this.trigger = trigger;
            this.steps = Collections.unmodifiableList(Arrays.asList(steps));
            this.tokenSaving = tokenSaving;
            this.stop = stop;
            this.task = task;
            this.checklist = Collections.unmodifiableList(
                    Arrays.asList(checklist));
        }

        /** Full task text prefilled into the workflow editor. */
        public String taskText() {
            StringBuilder sb = new StringBuilder(task);
            sb.append("\n\nKích hoạt: ").append(trigger).append("\nCác bước:");
            for (int i = 0; i < steps.size(); i++) {
                sb.append('\n').append(i + 1).append(". ").append(steps.get(i));
            }
            sb.append("\nTiết kiệm token: ").append(tokenSaving);
            sb.append("\nĐiểm dừng/báo cáo: ").append(stop);
            return sb.toString();
        }
    }

    private static final String REPORT =
            "Báo cáo ba mục: đã làm; chưa làm cần chốt; "
            + "tạm dừng chờ thông báo — kèm link, hash, số đo, test.";

    public static final List<Template> TEMPLATES =
            Collections.unmodifiableList(Arrays.asList(
            new Template("brief-mot-luot", "Brief một lượt tới final",
                    "Chị giao việc mới hoặc nói gửi qua Muse khác làm.",
                    new String[]{
                            "Main gom yêu cầu nguyên văn, phạm vi, giới hạn, nền/source/hash, tiêu chí nghiệm thu thành một brief duy nhất.",
                            "Router đề xuất Muse/tài khoản thực thi theo token còn, Off, chuyên môn, việc đang chạy; chị bấm mới giao.",
                            "Muse thực thi xác nhận ngắn: đã nhận, số phiên bản, nền, điểm chặn nếu có.",
                            "Bổ sung mới đánh số, gộp vào brief sống; chỉ xác nhận phần thay đổi.",
                            "Bàn giao source/patch/file, SHA256, test, ảnh/số đo, phần chưa test; Main kiểm chéo độc lập.",
                            "Chị duyệt final/up thì mới publish; gửi chị link đầy đủ mở trình duyệt ngoài."},
                    "Brief là gói ngữ cảnh duy nhất; các lượt sau chỉ gửi delta, hash và kết quả, không gửi lại lịch sử chat dài.",
                    "Dừng khi thiếu quyết định của chị, nền lệch, test fail hoặc cần quyền ngoài phạm vi; báo đúng điểm chặn và lựa chọn cần chốt.",
                    "Làm theo brief sống một lượt tới final: một brief, một số phiên bản, một đầu mối; bổ sung gộp vào cùng brief.",
                    new String[]{"Brief duy nhất, đủ phạm vi/giới hạn/nền/hash/tiêu chí nghiệm thu",
                            "Bàn giao kèm SHA256, test, phần chưa test", REPORT}),
            new Template("gom-bo-sung", "Gom bổ sung theo phiên bản",
                    "Chị gửi ảnh, nhận xét ngắn, lỗi mới hoặc ý tưởng trong lúc bản đang làm.",
                    new String[]{
                            "Main phân loại ngay: sửa trong bản hiện tại, ghi note bản sau, hay cần chị chốt phạm vi.",
                            "Sửa trong bản hiện tại: một tin bổ sung có tiêu đề phiên bản, nguyên văn yêu cầu, nguyên nhân đã rà, yêu cầu nghiệm thu.",
                            "Muse thực thi xác nhận đã gộp, không mở phiên bản mới, không đổi số bản.",
                            "Nhận xét có thể thay giới hạn cũ: hỏi chị một câu chốt phạm vi trước khi triển khai.",
                            "Cuối đợt đối chiếu danh sách bổ sung với bàn giao, từng mục đạt/chưa đạt."},
                    "Mỗi bổ sung chỉ chứa delta và bằng chứng cần thiết; không nhắc lại brief gốc.",
                    "Chỉ báo chị khi bổ sung làm đổi phạm vi, số phiên bản, thời gian hoặc cần quyết định.",
                    "Gom mọi bổ sung vào phiên bản đang làm, không mở việc rời, không đổi số bản.",
                    new String[]{"Bổ sung phân loại rõ: bản này/bản sau/cần chốt",
                            "Từng bổ sung đối chiếu đạt/chưa đạt cuối đợt", REPORT}),
            new Template("anh-loi-brief-sua", "Ảnh lỗi thành brief sửa",
                    "Chị gửi ảnh chụp màn hình kèm nhận xét ngắn.",
                    new String[]{
                            "Main đọc ảnh: màn hình, trạng thái tài khoản/phiên bản, lỗi nhìn thấy.",
                            "Đối chiếu source/log/token state tìm nguyên nhân, không chỉ mô tả lại ảnh.",
                            "Viết yêu cầu sửa theo hành vi mong muốn và cách test lại đúng cảnh trong ảnh.",
                            "Muse thực thi sửa, chụp lại cùng màn/cùng trạng thái, kèm số đo trước/sau.",
                            "Main kiểm ảnh thật và logic liên quan, gồm trường hợp biên cùng nguyên nhân."},
                    "Một ảnh đi kèm một gói nguyên nhân + nghiệm thu; không hỏi chị mô tả lại điều đã thấy trong ảnh.",
                    "Ảnh chưa đủ xác định tài khoản/phiên bản/trạng thái thì hỏi đúng một thông tin thiếu.",
                    "Từ ảnh lỗi: tìm nguyên nhân trong source/log, sửa, chụp lại cùng cảnh kèm số đo trước/sau.",
                    new String[]{"Nguyên nhân từ source/log, không chỉ mô tả ảnh",
                            "Ảnh chụp lại cùng màn/trạng thái, số đo trước/sau", REPORT}),
            new Template("dieu-phoi-token", "Điều phối theo token",
                    "Trước mỗi việc mới, việc nặng, kiểm chéo hoặc khi badge token đổi.",
                    new String[]{
                            "Đọc badge đã lưu ngay: ưu tiên token bổ sung/vô hạn còn nhiều, hạn mức tuần còn cao, tài khoản rảnh, đúng chuyên môn.",
                            "Tránh tài khoản Off, 0% cả hai chỉ số, đang streaming hoặc vừa fail token scan.",
                            "Việc ngắn dùng mức suy luận nhẹ; rà code/kiến trúc/kiểm chéo final dùng mức sâu hơn, giới hạn phạm vi file/log.",
                            "Việc dài chia gói khám phá/triển khai/kiểm chéo; mỗi gói kết thúc bằng tóm tắt trạng thái ngắn.",
                            "Tài khoản sắp hết token: bàn giao trạng thái trước khi cạn (đã làm, file/hash, test, bước tiếp, điểm chặn)."},
                    "Chọn đúng tài khoản ngay từ đầu, đọc token nhẹ, cache action-id/source hash, không poll/quét sâu, không retry 20 giây cho việc nền, dừng khi bằng chứng đủ.",
                    "Không tự chuyển việc nhạy cảm sang tài khoản khác nếu đổi người giữ dữ liệu/quyền; báo chị khi mọi tài khoản phù hợp đều thấp/Off.",
                    "Điều phối việc theo token: bổ sung/vô hạn trước, tuần sau; tránh Off/0%/đang streaming.",
                    new String[]{"Tài khoản được chọn còn token, không Off, không 0% cả hai chỉ số",
                            "Đọc token nhẹ, không quét sâu/retry thừa", REPORT}),
            new Template("kiem-cheo-bang-chung",
                    "Kiểm chéo/bàn giao chuẩn bằng chứng",
                    "Muse thực thi báo làm xong hoặc gửi file/link.",
                    new String[]{
                            "Kiểm hash, số phiên bản, nền source và danh sách file trước khi mở sâu.",
                            "Chạy test độc lập theo tiêu chí nghiệm thu; kiểm Desktop/Phone, sáng/tối, vai trò/tài khoản liên quan.",
                            "Đối chiếu từng yêu cầu trong brief sống: đạt/chưa đạt/chưa test.",
                            "Đạt thì chuẩn bị gói publish, chỉ up khi có duyệt up rõ.",
                            "Báo chị ba mục kèm link đầy đủ, hash, assets và giới hạn còn lại."},
                    "Kiểm theo checklist và delta file, không đọc lại toàn bộ source nếu hash/diff đã khoanh vùng thay đổi.",
                    "Test fail hoặc thiếu bằng chứng thì trả lại đúng mục fail, không yêu cầu làm lại toàn bộ.",
                    "Kiểm chéo độc lập theo brief sống và bàn giao chuẩn bằng chứng.",
                    new String[]{"Hash/phiên bản/nền/danh sách file khớp",
                            "Test độc lập theo tiêu chí nghiệm thu", REPORT}),
            new Template("theo-doi-diem-chan", "Theo dõi điểm chặn duyệt",
                    "Việc chờ chị hoặc người giao việc của Muse thực thi duyệt.",
                    new String[]{
                            "Ghi rõ ai duyệt, duyệt điều gì, brief/phiên bản nào, việc nào chưa được bắt đầu.",
                            "Các Muse chỉ xác nhận trạng thái một lần; không nhắn nhắc lặp, không lấy xác nhận phía này thay duyệt phía kia.",
                            "Được duyệt: Muse thực thi báo \"đã bắt đầu\" kèm nền/hash; Main cập nhật chị một lần.",
                            "Điểm chặn kéo dài hoặc đổi kế hoạch: báo chị ngắn gọn kèm lựa chọn xử lý."},
                    "Một bản ghi trạng thái dùng chung thay cho chuỗi tin hỏi/đáp lặp lại.",
                    "Không triển khai phần cần duyệt khi chưa có duyệt; phần chuẩn bị không đổi phạm vi chỉ làm nếu đã được phép rõ.",
                    "Theo dõi điểm chặn duyệt: ai duyệt, duyệt gì, việc nào chưa bắt đầu; không nhắc lặp.",
                    new String[]{"Điểm chặn ghi rõ người duyệt/nội dung/phiên bản",
                            "Chưa duyệt thì chưa triển khai phần cần duyệt", REPORT})));

    public static Template byId(String id) {
        for (Template t : TEMPLATES) if (t.id.equals(id)) return t;
        return null;
    }

    // ---------- router: propose only, never auto-assign ----------

    /** Plain account snapshot fed by TeamActivity from Store. */
    public static final class AccountInfo {
        public final int slot;
        public final String name;
        public final boolean used;
        public final boolean off;
        public final boolean busy; // active/streaming heavy work
        public final int weekly;        // -1 unknown
        public final int additional;    // -1 unknown/absent
        public final boolean additionalUnlimited;

        public AccountInfo(int slot, String name, boolean used, boolean off,
                           boolean busy, int weekly, int additional,
                           boolean additionalUnlimited) {
            this.slot = slot;
            this.name = name == null ? "" : name;
            this.used = used;
            this.off = off;
            this.busy = busy;
            this.weekly = weekly;
            this.additional = additional;
            this.additionalUnlimited = additionalUnlimited;
        }
    }

    public static final class Proposal {
        public final String role; // lam / kiem / chot
        public final AccountInfo account;
        public final String reason;

        Proposal(String role, AccountInfo account, String reason) {
            this.role = role;
            this.account = account;
            this.reason = reason;
        }
    }

    public static final class Excluded {
        public final AccountInfo account;
        public final String reason;

        Excluded(AccountInfo account, String reason) {
            this.account = account;
            this.reason = reason;
        }
    }

    public static final class RouterResult {
        /** Always false: Ha taps to assign, router only proposes. */
        public final boolean autoAssign = false;
        public final boolean needsHaTap = true;
        public final List<Proposal> proposals = new ArrayList<>();
        public final List<Excluded> excluded = new ArrayList<>();
    }

    /** Eligible = used, not Off, not 0% on both meters. An
     *  unknown meter is not treated as 0%. */
    public static boolean eligible(AccountInfo a) {
        if (a == null || !a.used || a.off) return false;
        if (a.additionalUnlimited) return true;
        if (a.additional > 0 || a.weekly > 0) return true;
        return a.weekly < 0 && a.additional < 0;
    }

    private static int score(AccountInfo a) {
        int s = 0;
        if (a.additionalUnlimited) s += 100000;
        if (a.additional > 0) s += 1000 + a.additional * 10;
        if (a.weekly > 0) s += a.weekly;
        if (a.weekly < 0 && a.additional < 0 && !a.additionalUnlimited) s += 1;
        if (!a.busy) s += 5;
        else s -= 500;
        return s;
    }

    /** Badge line: supplementary only when it exists, FIRST;
     *  otherwise weekly alone (1.9.11, no "--" placeholder). */
    public static String tokenLine(AccountInfo a) {
        StringBuilder sb = new StringBuilder();
        if (a.additional >= 0 || a.additionalUnlimited) {
            sb.append("Token bổ sung ")
                    .append(a.additional >= 0
                            ? a.additional + "%" : "∞")
                    .append(a.additionalUnlimited
                            ? " · không hết hạn" : "");
        }
        if (a.weekly >= 0) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append("Hạn mức tuần ").append(a.weekly).append("%");
        }
        return sb.length() > 0 ? sb.toString() : "Token chưa đọc";
    }

    private static String reasonOf(AccountInfo a) {
        String r = tokenLine(a);
        return a.busy ? r : r + " · đang rảnh";
    }

    public static RouterResult propose(List<AccountInfo> accounts) {
        RouterResult out = new RouterResult();
        List<AccountInfo> ranked = new ArrayList<>();
        if (accounts != null) {
            for (AccountInfo a : accounts) {
                if (a == null || !a.used) continue;
                if (eligible(a)) ranked.add(a);
                else out.excluded.add(new Excluded(a, a.off
                        ? "Ngủ đông — tắt nền, vẫn đăng nhập"
                        : "0% cả hai chỉ số token"));
            }
        }
        Collections.sort(ranked, (x, y) -> {
            int d = score(y) - score(x);
            return d != 0 ? d : x.slot - y.slot;
        });
        String[] roles = {"lam", "kiem", "chot"};
        for (int i = 0; i < roles.length && !ranked.isEmpty(); i++) {
            AccountInfo a = ranked.get(Math.min(i, ranked.size() - 1));
            out.proposals.add(new Proposal(roles[i], a, reasonOf(a)));
        }
        return out;
    }
}
