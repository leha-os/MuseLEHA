/*
 * MuseLEHA - Copyright Le Ha
 * SPDX-License-Identifier: Apache-2.0
 */
package com.leha.museleha;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * Optional app lock: PIN (salted SHA-256 in settings.json, never backed up)
 * plus biometric unlock when the device supports it. Locks on launch and
 * after the configured time away; navigation inside the app never re-locks.
 * Background services / scheduled jobs never pass through here, so the lock
 * cannot block automation.
 */
public final class AppLock {
    private AppLock() {}

    // Per-process state (each account process locks independently).
    private static boolean unlockedThisProcess = false;
    private static long pausedAt = 0;
    private static boolean dialogShowing = false;

    public static boolean enabled(Context ctx) {
        return Store.settingBool(ctx, "lockEnabled", false)
                && !Store.settingString(ctx, "pinHash", "").isEmpty();
    }

    public static boolean hasPin(Context ctx) {
        return !Store.settingString(ctx, "pinHash", "").isEmpty();
    }

    /** Minutes away before re-lock; 0 = lock as soon as the app is left. */
    public static int timeoutMinutes(Context ctx) {
        return Store.settingInt(ctx, "lockTimeoutMin", 1);
    }

    public static boolean biometricWanted(Context ctx) {
        return Store.settingBool(ctx, "lockBiometric", true);
    }

    public static void onPaused() {
        pausedAt = System.currentTimeMillis();
    }

    /** Call from Activity.onResume; runs {@code after} once unlocked. */
    public static void check(final Activity activity, final Runnable after) {
        if (!enabled(activity)) {
            if (after != null) after.run();
            return;
        }
        long now = System.currentTimeMillis();
        boolean internal = Store.recentInternalNav(activity, 4000);
        boolean need;
        if (!unlockedThisProcess) {
            need = !internal;
        } else if (pausedAt > 0 && !internal) {
            long away = now - pausedAt;
            need = away >= timeoutMinutes(activity) * 60_000L;
        } else {
            need = false;
        }
        pausedAt = 0;
        if (!need) {
            unlockedThisProcess = true;
            if (after != null) after.run();
            return;
        }
        if (dialogShowing) return;
        showLock(activity, after);
    }

    private static void showLock(final Activity activity, final Runnable after) {
        dialogShowing = true;
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        final EditText pin = new EditText(activity);
        pin.setHint("Mã PIN");
        pin.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setGravity(Gravity.CENTER);
        pin.setTextSize(20);
        Ui.styleInput(activity, pin);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Ui.dp(activity, 200), LinearLayout.LayoutParams.WRAP_CONTENT);
        pin.setLayoutParams(lp);
        box.addView(pin);
        final TextView error = Ui.label(activity, "", 13, Ui.danger(activity), false);
        error.setGravity(Gravity.CENTER);
        error.setPadding(0, Ui.dp(activity, 8), 0, 0);
        box.addView(error);
        final AlertDialog[] holder = new AlertDialog[1];
        List<Ui.Action> actions = new ArrayList<>();
        if (biometricAvailable(activity) && biometricWanted(activity)) {
            actions.add(new Ui.Action(R.drawable.ic_fingerprint,
                    "Vân tay / khuôn mặt", false, false, false,
                    () -> promptBiometric(activity,
                            () -> unlock(holder[0], after),
                            () -> error.setText("Chưa mở được bằng sinh trắc học"))));
        }
        actions.add(new Ui.Action(R.drawable.ic_lock, "Mở khoá", true, false, false,
                () -> {
                    if (verifyPin(activity, pin.getText().toString())) {
                        unlock(holder[0], after);
                    } else {
                        error.setText("Sai mã PIN");
                        pin.setText("");
                    }
                }));
        AlertDialog dialog = Ui.sheet(activity, R.drawable.ic_shield,
                "MuseLEHA đang khoá", null, box, actions);
        holder[0] = dialog;
        dialog.setCancelable(false);
        dialog.setOnDismissListener(d -> dialogShowing = false);
        if (biometricAvailable(activity) && biometricWanted(activity)) {
            promptBiometric(activity, () -> unlock(dialog, after), null);
        }
    }

    private static void unlock(AlertDialog dialog, Runnable after) {
        unlockedThisProcess = true;
        pausedAt = 0;
        dialogShowing = false;
        try { dialog.dismiss(); } catch (Exception ignored) {}
        if (after != null) after.run();
    }

    // ---------- PIN storage ----------

    private static String hash(String saltHex, String pin) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((saltHex + ":" + pin)
                    .getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    public static void setPin(Context ctx, String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        StringBuilder sb = new StringBuilder();
        for (byte b : salt) sb.append(String.format("%02x", b));
        Store.putSetting(ctx, "pinSalt", sb.toString());
        Store.putSetting(ctx, "pinHash", hash(sb.toString(), pin));
        unlockedThisProcess = true;
    }

    public static boolean verifyPin(Context ctx, String pin) {
        if (pin == null || pin.isEmpty()) return false;
        String salt = Store.settingString(ctx, "pinSalt", "");
        String expected = Store.settingString(ctx, "pinHash", "");
        return !expected.isEmpty() && expected.equals(hash(salt, pin));
    }

    public static void clearPin(Context ctx) {
        Store.putSetting(ctx, "pinSalt", null);
        Store.putSetting(ctx, "pinHash", null);
        Store.putSetting(ctx, "lockEnabled", false);
    }

    /** Ask for the current PIN (change/disable); runs {@code after} if right. */
    public static void confirmPin(final Activity activity, final Runnable after) {
        if (!hasPin(activity)) {
            after.run();
            return;
        }
        final EditText pin = new EditText(activity);
        pin.setHint("Mã PIN hiện tại");
        pin.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        Ui.styleInput(activity, pin);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(pin);
        final AlertDialog[] holder = new AlertDialog[1];
        List<Ui.Action> actions = new ArrayList<>();
        actions.add(new Ui.Action(R.drawable.ic_x, "Huỷ", false, false, null));
        actions.add(new Ui.Action(R.drawable.ic_check, "Xác nhận", true, false, false,
                () -> {
                    if (verifyPin(activity, pin.getText().toString())) {
                        holder[0].dismiss();
                        after.run();
                    } else {
                        Toast.makeText(activity, "Sai mã PIN", Toast.LENGTH_SHORT).show();
                    }
                }));
        holder[0] = Ui.sheet(activity, R.drawable.ic_key,
                "Nhập mã PIN", null, box, actions);
    }

    /** Set/change PIN dialog (4-8 digits, entered twice). */
    public static void setPinDialog(final Activity activity, final Runnable after) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        final EditText pin1 = new EditText(activity);
        pin1.setHint("Mã PIN mới (4-8 số)");
        pin1.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        Ui.styleInput(activity, pin1);
        final EditText pin2 = new EditText(activity);
        pin2.setHint("Nhập lại mã PIN");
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
        actions.add(new Ui.Action(R.drawable.ic_x, "Huỷ", false, false, null));
        actions.add(new Ui.Action(R.drawable.ic_save, "Lưu", true, false, false,
                () -> {
                    String p1 = pin1.getText().toString();
                    if (p1.length() < 4 || p1.length() > 8
                            || !p1.matches("[0-9]+")) {
                        Toast.makeText(activity, "PIN phải là 4-8 chữ số",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!p1.equals(pin2.getText().toString())) {
                        Toast.makeText(activity, "Mã PIN không khớp",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    setPin(activity, p1);
                    Store.putSetting(activity, "lockEnabled", true);
                    Toast.makeText(activity, "Đã bật khoá ứng dụng",
                            Toast.LENGTH_SHORT).show();
                    holder[0].dismiss();
                    if (after != null) after.run();
                }));
        holder[0] = Ui.sheet(activity, R.drawable.ic_lock,
                "Đặt mã PIN", null, box, actions);
    }

    // ---------- biometrics (framework API, no androidx) ----------

    public static boolean biometricAvailable(Context ctx) {
        if (Build.VERSION.SDK_INT < 29) return false;
        try {
            android.hardware.biometrics.BiometricManager bm =
                    (android.hardware.biometrics.BiometricManager)
                            ctx.getSystemService(Context.BIOMETRIC_SERVICE);
            return bm != null && bm.canAuthenticate()
                    == android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS;
        } catch (Exception e) {
            return false;
        }
    }

    private static void promptBiometric(final Activity activity,
                                        final Runnable onOk, final Runnable onFail) {
        if (Build.VERSION.SDK_INT < 28) {
            if (onFail != null) onFail.run();
            return;
        }
        try {
            BiometricPrompt prompt = new BiometricPrompt.Builder(activity)
                    .setTitle("Mở khoá MuseLEHA")
                    .setNegativeButton("Dùng mã PIN", activity.getMainExecutor(),
                            (dialog, which) -> { })
                    .build();
            prompt.authenticate(new CancellationSignal(), activity.getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(
                                BiometricPrompt.AuthenticationResult result) {
                            onOk.run();
                        }

                        @Override
                        public void onAuthenticationError(int code, CharSequence msg) {
                            // User cancelled / chose PIN: stay on the PIN dialog.
                            if (code != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                                    && code != 13 /* negative button: user chose PIN */
                                    && onFail != null) {
                                onFail.run();
                            }
                        }
                    });
        } catch (Exception e) {
            if (onFail != null) onFail.run();
        }
    }
}
