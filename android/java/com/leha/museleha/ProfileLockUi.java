package com.leha.museleha;

import android.app.Activity;
import android.app.AlertDialog;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Profile lock UI (1.9.15): PIN (PBKDF2 record in profiles.json,
 * never plaintext) + framework BiometricPrompt when the device
 * supports it and the profile allows it. Lockout after repeated
 * failures persists in the profile record. Unlock state is
 * per-process: switching to an account of a locked profile in a
 * fresh process asks again (Pawxy-style), warm return does not.
 */
public final class ProfileLockUi {
    private ProfileLockUi() {}

    private static final java.util.Set<String> UNLOCKED =
            java.util.Collections.synchronizedSet(
                    new java.util.HashSet<>());

    public static boolean isUnlocked(Profiles.Profile pr) {
        return pr == null || !pr.locked() || UNLOCKED.contains(pr.id);
    }

    public static void markUnlocked(String profileId) {
        if (profileId != null) UNLOCKED.add(profileId);
    }

    public static void relock(String profileId) {
        UNLOCKED.remove(profileId);
    }

    /** Gate: run {@code after} once unlocked (or immediately). */
    public static void check(final Activity activity,
                             final Profiles.Profile pr,
                             final Runnable after) {
        if (isUnlocked(pr)) {
            if (after != null) after.run();
            return;
        }
        showUnlock(activity, pr, after);
    }

    private static Profiles.Profile fresh(Activity activity,
                                          Profiles.Profile pr) {
        return Profiles.byId(Store.loadProfiles(activity), pr.id);
    }

    private static void save(Activity activity, Profiles.Profile pr) {
        List<Profiles.Profile> list = Store.loadProfiles(activity);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(pr.id)) list.set(i, pr);
        }
        Store.saveProfiles(activity, list);
    }

    private static void showUnlock(final Activity activity,
                                   final Profiles.Profile pr0,
                                   final Runnable after) {
        final Profiles.Profile pr = fresh(activity, pr0);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView info = Ui.label(activity,
                "Hồ sơ \"" + pr.name + "\" đang khoá. Nhập PIN"
                        + (pr.pinBiometric
                                && AppLock.biometricAvailable(activity)
                                ? " hoặc dùng vân tay/khuôn mặt." : "."),
                13, Ui.muted(activity), false);
        info.setGravity(Gravity.CENTER);
        box.addView(info);
        final EditText pin = new EditText(activity);
        pin.setHint("Mã PIN hồ sơ");
        pin.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setGravity(Gravity.CENTER);
        pin.setTextSize(18);
        Ui.styleInput(activity, pin);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Ui.dp(activity, 200),
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(activity, 10), 0, 0);
        pin.setLayoutParams(lp);
        box.addView(pin);
        final TextView error = Ui.label(activity, "", 13,
                Ui.danger(activity), false);
        error.setGravity(Gravity.CENTER);
        error.setPadding(0, Ui.dp(activity, 8), 0, 0);
        box.addView(error);
        final AlertDialog[] holder = new AlertDialog[1];
        Runnable unlock = () -> {
            Profiles.Profile p = fresh(activity, pr);
            p.pinFailures = 0;
            p.pinLockedUntilMs = 0;
            save(activity, p);
            markUnlocked(pr.id);
            if (holder[0] != null) holder[0].dismiss();
            if (after != null) after.run();
        };
        List<Ui.Action> actions = new ArrayList<>();
        actions.add(new Ui.Action(R.drawable.ic_x, "Thoát",
                false, false, false, () -> {
                    if (holder[0] != null) holder[0].dismiss();
                    activity.finish();
                }));
        if (pr.pinBiometric && AppLock.biometricAvailable(activity)) {
            actions.add(new Ui.Action(R.drawable.ic_fingerprint,
                    "Vân tay / khuôn mặt", false, false, false,
                    () -> promptBiometric(activity, pr, unlock,
                            () -> error.setText(
                                    "Chưa mở được bằng sinh trắc học"))));
        }
        actions.add(new Ui.Action(R.drawable.ic_lock, "Mở khoá",
                true, false, false, () -> {
                    Profiles.Profile p = fresh(activity, pr);
                    long remain = PinLock.lockoutRemainingMs(
                            p.pinLockedUntilMs,
                            System.currentTimeMillis());
                    if (remain > 0) {
                        error.setText("Sai nhiều lần — chờ "
                                + ((remain + 999) / 1000)
                                + " giây rồi thử lại");
                        return;
                    }
                    if (PinLock.verify(p.pinRecord,
                            pin.getText().toString())) {
                        unlock.run();
                    } else {
                        p.pinFailures++;
                        int lockSec = PinLock.lockoutSeconds(
                                p.pinFailures);
                        if (lockSec > 0) {
                            p.pinLockedUntilMs =
                                    System.currentTimeMillis()
                                            + lockSec * 1000L;
                        }
                        save(activity, p);
                        error.setText(lockSec > 0
                                ? "Sai PIN — khoá thử lại " + lockSec
                                        + " giây"
                                : "Sai mã PIN hồ sơ");
                        pin.setText("");
                    }
                }));
        AlertDialog dialog = Ui.sheet(activity, R.drawable.ic_shield,
                "Hồ sơ đang khoá", null, box, actions);
        holder[0] = dialog;
        dialog.setCancelable(false);
        if (pr.pinBiometric && AppLock.biometricAvailable(activity)) {
            promptBiometric(activity, pr, unlock, null);
        }
    }

    private static void promptBiometric(Activity activity,
            Profiles.Profile pr, Runnable onOk, Runnable onFail) {
        if (Build.VERSION.SDK_INT < 28) {
            if (onFail != null) onFail.run();
            return;
        }
        try {
            BiometricPrompt prompt = new BiometricPrompt.Builder(activity)
                    .setTitle("Mở khoá hồ sơ " + pr.name)
                    .setNegativeButton("Dùng mã PIN",
                            activity.getMainExecutor(),
                            (d, w) -> { })
                    .build();
            prompt.authenticate(new CancellationSignal(),
                    activity.getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(
                                BiometricPrompt.AuthenticationResult r) {
                            onOk.run();
                        }
                        @Override public void onAuthenticationError(
                                int code, CharSequence msg) {
                            if (code != BiometricPrompt
                                            .BIOMETRIC_ERROR_USER_CANCELED
                                    && code != 13 && onFail != null) {
                                onFail.run();
                            }
                        }
                    });
        } catch (Exception e) {
            if (onFail != null) onFail.run();
        }
    }

    /** Set/change/remove profile PIN (verifies current first). */
    public static void managePin(final Activity activity,
                                 final Profiles.Profile pr0,
                                 final Runnable after) {
        final Profiles.Profile pr = fresh(activity, pr0);
        if (pr.locked()) {
            // Verify current PIN before any change.
            final EditText cur = new EditText(activity);
            cur.setHint("PIN hiện tại");
            cur.setInputType(InputType.TYPE_CLASS_NUMBER
                    | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            Ui.styleInput(activity, cur);
            LinearLayout box = new LinearLayout(activity);
            box.setOrientation(LinearLayout.VERTICAL);
            box.addView(cur);
            final AlertDialog[] holder = new AlertDialog[1];
            List<Ui.Action> actions = new ArrayList<>();
            actions.add(new Ui.Action(R.drawable.ic_x, "Huỷ",
                    false, false, null));
            actions.add(new Ui.Action(R.drawable.ic_trash, "Bỏ khoá",
                    false, true, false, () -> {
                        if (!PinLock.verify(pr.pinRecord,
                                cur.getText().toString())) {
                            Toast.makeText(activity, "Sai PIN",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        Profiles.Profile p = fresh(activity, pr);
                        p.pinRecord = "";
                        p.pinFailures = 0;
                        p.pinLockedUntilMs = 0;
                        save(activity, p);
                        relock(pr.id);
                        holder[0].dismiss();
                        Toast.makeText(activity, "Đã bỏ khoá hồ sơ",
                                Toast.LENGTH_SHORT).show();
                        if (after != null) after.run();
                    }));
            actions.add(new Ui.Action(R.drawable.ic_fingerprint,
                    pr.pinBiometric
                            ? "Tắt vân tay/khuôn mặt"
                            : "Bật vân tay/khuôn mặt",
                    false, false, false, () -> {
                        if (!PinLock.verify(pr.pinRecord,
                                cur.getText().toString())) {
                            Toast.makeText(activity, "Sai PIN",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        Profiles.Profile p = fresh(activity, pr);
                        p.pinBiometric = !p.pinBiometric;
                        save(activity, p);
                        holder[0].dismiss();
                        Toast.makeText(activity, p.pinBiometric
                                ? "Đã bật sinh trắc học cho hồ sơ"
                                : "Đã tắt sinh trắc học, chỉ dùng PIN",
                                Toast.LENGTH_SHORT).show();
                        if (after != null) after.run();
                    }));
            actions.add(new Ui.Action(R.drawable.ic_check, "Đổi PIN",
                    true, false, false, () -> {
                        if (!PinLock.verify(pr.pinRecord,
                                cur.getText().toString())) {
                            Toast.makeText(activity, "Sai PIN",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        holder[0].dismiss();
                        setPinDialog(activity, pr, after);
                    }));
            holder[0] = Ui.sheet(activity, R.drawable.ic_lock,
                    "Khoá hồ sơ " + pr.name,
                    "PIN lưu dạng băm PBKDF2, không lưu mã gốc",
                    box, actions);
        } else {
            setPinDialog(activity, pr, after);
        }
    }

    private static void setPinDialog(final Activity activity,
                                     final Profiles.Profile pr,
                                     final Runnable after) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        final EditText pin1 = new EditText(activity);
        pin1.setHint("PIN mới (4-12 số)");
        pin1.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        Ui.styleInput(activity, pin1);
        final EditText pin2 = new EditText(activity);
        pin2.setHint("Nhập lại PIN");
        pin2.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        Ui.styleInput(activity, pin2);
        box.addView(pin1);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp2.setMargins(0, Ui.dp(activity, 10), 0, 0);
        pin2.setLayoutParams(lp2);
        box.addView(pin2);
        final AlertDialog[] holder = new AlertDialog[1];
        List<Ui.Action> actions = new ArrayList<>();
        actions.add(new Ui.Action(R.drawable.ic_x, "Huỷ",
                false, false, null));
        actions.add(new Ui.Action(R.drawable.ic_save, "Lưu khoá",
                true, false, false, () -> {
                    String p1 = pin1.getText().toString();
                    if (!PinLock.validPin(p1)) {
                        Toast.makeText(activity,
                                "PIN phải là 4-12 chữ số",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!p1.equals(pin2.getText().toString())) {
                        Toast.makeText(activity, "PIN không khớp",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Profiles.Profile p = fresh(activity, pr);
                    p.pinRecord = PinLock.createRecord(p1);
                    p.pinFailures = 0;
                    p.pinLockedUntilMs = 0;
                    save(activity, p);
                    markUnlocked(pr.id);
                    holder[0].dismiss();
                    Toast.makeText(activity,
                            "Đã khoá hồ sơ " + pr.name,
                            Toast.LENGTH_SHORT).show();
                    if (after != null) after.run();
                }));
        holder[0] = Ui.sheet(activity, R.drawable.ic_lock,
                "Đặt PIN hồ sơ " + pr.name, null, box, actions);
    }
}
