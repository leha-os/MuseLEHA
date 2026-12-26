package com.leha.museleha;

import android.content.Intent;
import android.net.VpnService;

/**
 * WireGuard tunnel placeholder (1.9.15) — NOT a working VPN.
 *
 * Decision with evidence: a real tunnel needs the native
 * wireguard-go backend (.so per ABI, Go+NDK build) driven from a
 * VpnService. This app builds manually (aapt2 + javac + d8, no
 * Gradle/NDK/Go in the pipeline or CI signing flow), and
 * vendoring prebuilt native binaries from an unverified source
 * would add megabytes plus supply-chain risk. So 1.9.15 ships
 * encrypted per-profile .conf management (WireGuard.java) and
 * this skeleton, which NEVER calls establish(), never shows a
 * connected state, and stops itself immediately if started.
 * The UI label is WireGuard.NOT_CONNECTED_LABEL everywhere.
 */
public class MuseVpnService extends VpnService {
    public static final String STATUS = "not-connected";

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Deliberately no establish(): no tunnel in this build.
        stopSelf(startId);
        return START_NOT_STICKY;
    }

    @Override
    public void onRevoke() {
        stopSelf();
    }
}
