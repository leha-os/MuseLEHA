/*
 * MuseLEHA - Copyright Le Ha
 * SPDX-License-Identifier: Apache-2.0
 */
package com.leha.museleha;

/** JVM tests for 1.7.3 manual-download URL classification + naming.
 *  Synthetic cases: xlsx/apk/image/pdf/zip, blob, data, redirect target,
 *  nameless endpoint, chat page (must NOT download). */
public final class DownloadUrlTest {
    private static int passed = 0;

    private static void eq(String label, Object expected, Object actual) {
        if (!String.valueOf(expected).equals(String.valueOf(actual))) {
            throw new AssertionError(label + ": expected <" + expected
                    + "> but got <" + actual + ">");
        }
        passed++;
        System.out.println("PASS " + label + " -> " + actual);
    }

    public static void main(String[] args) {
        // Classification: files yes, pages no.
        eq("xlsx", true, FileNames.isDownloadUrl(
                "https://muse.ai/files/1/2/abc/Bao-cao.xlsx"));
        eq("apk", true, FileNames.isDownloadUrl(
                "https://muse.ai/files/1/2/abc/MuseLEHA-1.7.3.apk?x=1"));
        eq("image", true, FileNames.isDownloadUrl(
                "https://cdn.example.com/img/photo.png"));
        eq("pdf", true, FileNames.isDownloadUrl(
                "https://muse.ai/files/1/tai-lieu.pdf"));
        eq("zip", true, FileNames.isDownloadUrl(
                "https://muse.ai/files/1/source.zip"));
        eq("blob", true, FileNames.isDownloadUrl(
                "blob:https://muse.ai/9f2c-uuid"));
        eq("data", true, FileNames.isDownloadUrl(
                "data:application/pdf;base64,JVBERi0="));
        eq("endpoint", true, FileNames.isDownloadUrl(
                "https://muse.ai/api/attachments/123/download"));
        eq("redirect-target", true, FileNames.isDownloadUrl(
                "https://storage.example.com/signed/bao-cao.xlsx?sig=abc"));
        eq("chat-page", false, FileNames.isDownloadUrl(
                "https://muse.ai/chat/abc-123"));
        eq("home", false, FileNames.isDownloadUrl("https://muse.ai/"));
        eq("file-preview-noext", false, FileNames.isDownloadUrl(
                "https://muse.ai/files/12345"));

        // Naming: original name+ext kept, never .bin/domain.
        eq("name-xlsx", "Báo cáo.xlsx", FileNames.resolve(
                "attachment; filename*=UTF-8''B%C3%A1o%20c%C3%A1o.xlsx",
                "https://muse.ai/api/attachments/123/download",
                null, "application/octet-stream"));
        eq("name-nameless-sniff-zip", "tep-tai-ve.zip",
                FileNames.resolveWithSniff(null,
                        "https://muse.ai/api/attachments/123/download",
                        null, "application/octet-stream",
                        new byte[]{0x50, 0x4B, 3, 4, 0, 0}));
        eq("name-card-apk", "MuseLEHA-1.7.3.apk",
                FileNames.resolveWithSniff(null,
                        "https://muse.ai/api/download?id=9",
                        "MuseLEHA-1.7.3.apk", "application/octet-stream",
                        new byte[]{0x50, 0x4B, 3, 4, 0, 0}));
        eq("name-pdf-sniff", "tai-lieu.pdf",
                FileNames.resolveWithSniff(null,
                        "https://muse.ai/files/xyz", "tai-lieu.pdf",
                        null, "%PDF-1.7".getBytes()));
        eq("name-png-sniff", "anh.png",
                FileNames.resolveWithSniff(null, null, "anh.bin",
                        "image/png",
                        new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10}));
        eq("data-mime", "application/pdf",
                FileNames.dataUrlMime("data:application/pdf;base64,JVBERi0="));
        eq("data-mime-default", "text/plain",
                FileNames.dataUrlMime("data:,hello"));

        System.out.println("DownloadUrlTest: " + passed + "/" + passed + " PASS");
    }
}
