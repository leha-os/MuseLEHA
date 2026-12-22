/*
 * MuseLEHA - Copyright Le Ha
 * SPDX-License-Identifier: Apache-2.0
 */
package com.leha.museleha;

import java.util.HashSet;
import java.util.Set;

/** JVM tests for download filename resolution. Run:
 *  javac -d /tmp/mltest src/java/com/leha/museleha/FileNames.java \
 *        src/test/com/leha/museleha/FileNamesTest.java
 *  java -cp /tmp/mltest com.leha.museleha.FileNamesTest */
public final class FileNamesTest {
    private static int passed = 0;

    private static void eq(String label, String expected, String actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError(label + ": expected <" + expected
                    + "> but got <" + actual + ">");
        }
        passed++;
        System.out.println("PASS " + label + " -> " + actual);
    }

    public static void main(String[] args) {
        // The 1.1.0 defect: Muse file link must keep name + .apk extension.
        eq("url-apk", "MuseLEHA-1.1.0.apk", FileNames.resolve(null,
                "https://muse.ai/files/1338277066038421/1195550952947078/abc/MuseLEHA-1.1.0.apk",
                null, null));
        eq("url-apk-query", "MuseLEHA-1.2.0.apk", FileNames.resolve(null,
                "https://muse.ai/files/x/MuseLEHA-1.2.0.apk?token=zzz#frag",
                "muse.ai", "application/octet-stream"));
        // Content-Disposition wins, incl. RFC 5987 UTF-8.
        eq("cd-plain", "Bao cao thang 12.pdf", FileNames.resolve(
                "attachment; filename=\"Bao cao thang 12.pdf\"",
                "https://muse.ai/files/x/download", null, "application/pdf"));
        eq("cd-utf8", "Báo cáo.pdf", FileNames.resolve(
                "attachment; filename*=UTF-8''B%C3%A1o%20c%C3%A1o.pdf",
                "https://muse.ai/files/x/download", null, "application/pdf"));
        // Domain suggestion is never a filename; MIME gives the extension.
        eq("domain-suggestion", "download.pdf", FileNames.resolve(null,
                "https://muse.ai/files/x/download", "muse.ai", "application/pdf"));
        eq("domain-only", "tep-tai-ve.pdf", FileNames.resolve(null,
                "https://muse.ai/", "muse.ai", "application/pdf"));
        eq("no-ext-mime", "report.pdf", FileNames.resolve(null,
                "https://muse.ai/files/x/report", null, "application/pdf"));
        eq("bogus-tld-ext", "tep-tai-ve.apk", FileNames.resolve(null,
                "https://muse.ai/files/x/MUmuse.aimuse.ai", null,
                "application/vnd.android.package-archive"));
        // Card text suggestion: only the filename token is kept.
        eq("card-text", "MuseLEHA-1.1.0.apk", FileNames.resolve(null,
                "https://muse.ai/files/x/download",
                "MuseLEHA-1.1.0.apk 86.672 byte", null));
        // Percent-encoded URL segment.
        eq("url-encoded", "my file (1).zip", FileNames.resolve(null,
                "https://muse.ai/files/x/my%20file%20(1).zip", null, null));
        // Dedupe before extension.
        Set<String> existing = new HashSet<>();
        existing.add("MuseLEHA-1.1.0.apk");
        existing.add("MuseLEHA-1.1.0 (1).apk");
        eq("dedupe", "MuseLEHA-1.1.0 (2).apk",
                FileNames.dedupe("MuseLEHA-1.1.0.apk", existing));
        eq("dedupe-free", "new.pdf", FileNames.dedupe("new.pdf", existing));
        // HTML mismatch guard.
        eq("html-mismatch", "true", String.valueOf(
                FileNames.isHtmlMismatch("text/html; charset=utf-8", "a.apk")));
        eq("html-ok", "false", String.valueOf(
                FileNames.isHtmlMismatch("text/html", "page.html")));
        eq("zip-ok", "false", String.valueOf(
                FileNames.isHtmlMismatch("application/zip", "a.zip")));

        // ---- 1.4.1 .bin bug ----
        byte[] pk = {0x50,0x4B,0x03,0x04,0,0,0,0};
        byte[] pdf = {'%','P','D','F','-','1','.','7'};
        byte[] png = {(byte)0x89,'P','N','G',0x0D,0x0A,0x1A,0x0A};
        byte[] jpg = {(byte)0xFF,(byte)0xD8,(byte)0xFF,(byte)0xE0,0,0};
        // octet-stream + card/link text name -> exact original name
        eq("bin-octet-linktext", "MuseLEHA-1.4.0.apk",
                FileNames.resolveWithSniff(null,
                "https://muse.ai/files/123/456/download",
                "MuseLEHA-1.4.0.apk", "application/octet-stream", pk));
        // octet-stream, no name, PK magic -> .zip (apk only with apk hint)
        eq("bin-octet-pk-zip", "tep-tai-ve.zip",
                FileNames.resolveWithSniff(null,
                "https://muse.ai/files/123/download", null,
                "application/octet-stream", pk));
        eq("bin-octet-pk-apk-hint", "app.apk",
                FileNames.applySniffed("app.bin", pk, "app.apk"));
        // .bin in URL segment replaced by sniffed ext
        eq("bin-url-pdf", "report.pdf",
                FileNames.resolveWithSniff(null,
                "https://muse.ai/files/x/report.bin", null,
                "application/octet-stream", pdf));
        eq("bin-name-png", "anh.png",
                FileNames.applySniffed("anh.bin", png, null));
        eq("tmp-name-jpg", "photo.jpg",
                FileNames.applySniffed("photo.tmp", jpg, null));
        // CD filename .bin loses to suggested real name
        eq("bin-cd-vs-suggested", "MuseLEHA-1.4.1.apk",
                FileNames.resolveWithSniff(
                "attachment; filename=\"download.bin\"",
                "https://muse.ai/files/x/download",
                "MuseLEHA-1.4.1.apk", "application/octet-stream", pk));
        // unknown content: never invent .bin, keep base name
        eq("bin-unknown-strip", "datafile",
                FileNames.applySniffed("datafile.bin",
                new byte[]{1,2,3,4,5}, null));
        eq("noext-unknown-keep", "tep-tai-ve",
                FileNames.resolveWithSniff(null, "https://muse.ai/files/x/",
                null, "application/octet-stream", new byte[]{9,9,9,9}));
        // real name/ext untouched even if magic is zip-family
        eq("keep-docx", "Bao cao.docx",
                FileNames.resolveWithSniff(null,
                "https://muse.ai/files/x/Bao%20cao.docx", null,
                "application/octet-stream", pk));
        System.out.println("ALL " + passed + " TESTS PASS");
    }
}
