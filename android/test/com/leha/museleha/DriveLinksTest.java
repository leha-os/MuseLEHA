package com.leha.museleha;

/** JVM tests: Drive view URL rewrite + confirm/virus-scan interstitial
 *  form & link extraction (synthetic Drive-like fixtures). */
public final class DriveLinksTest {
    private static int passed = 0;
    private static void eq(String label, Object expected, Object actual) {
        if (!String.valueOf(expected).equals(String.valueOf(actual))) {
            throw new AssertionError(label + ": expected <" + expected
                    + "> but got <" + actual + ">");
        }
        passed++; System.out.println("PASS " + label + " -> " + actual);
    }
    public static void main(String[] args) {
        eq("view-url",
            "https://drive.usercontent.google.com/download?id=1JhhIWzrLpnYc6J56S1bP-8yTLeP5wOX1&export=download&confirm=t",
            DriveLinks.directDownloadUrl(
              "https://drive.google.com/file/d/1JhhIWzrLpnYc6J56S1bP-8yTLeP5wOX1/view?usp=drivesdk"));
        eq("open-url",
            "https://drive.usercontent.google.com/download?id=AbC_123-xyz09&export=download&confirm=t",
            DriveLinks.directDownloadUrl(
              "https://drive.google.com/open?id=AbC_123-xyz09"));
        eq("non-drive", "https://muse.ai/files/a.apk",
            DriveLinks.directDownloadUrl("https://muse.ai/files/a.apk"));

        String form = "<html><body><p>Google Drive can't scan this file "
            + "for viruses.</p><form id=\"download-form\" "
            + "action=\"https://drive.usercontent.google.com/download\" "
            + "method=\"get\">"
            + "<input type=\"hidden\" name=\"id\" value=\"FILEID123456\">"
            + "<input type=\"hidden\" name=\"export\" value=\"download\">"
            + "<input type=\"hidden\" name=\"confirm\" value=\"t\">"
            + "<input type=\"hidden\" name=\"uuid\" value=\"u-1-2-3\">"
            + "<input type=\"submit\" value=\"Download anyway\"></form>"
            + "</body></html>";
        eq("interstitial-form",
            "https://drive.usercontent.google.com/download?id=FILEID123456&export=download&confirm=t&uuid=u-1-2-3",
            DriveLinks.confirmUrlFromHtml(form,
              "https://drive.usercontent.google.com/download?id=FILEID123456&export=download"));
        eq("interstitial-detect", true, DriveLinks.looksLikeInterstitial(form));

        String link = "<a href=\"https://drive.usercontent.google.com/download?id=X1234567890&amp;export=download&amp;confirm=t&amp;uuid=zz\">Download anyway</a>";
        eq("interstitial-link",
            "https://drive.usercontent.google.com/download?id=X1234567890&export=download&confirm=t&uuid=zz",
            DriveLinks.confirmUrlFromHtml(link, "https://drive.google.com/uc?id=X1234567890"));

        eq("login-page-null", "null", String.valueOf(
            DriveLinks.confirmUrlFromHtml(
              "<html><form action=\"https://accounts.google.com/signin\">"
              + "<input name=\"Email\" value=\"\"></form></html>",
              "https://accounts.google.com/signin")));
        eq("file-id", "1JhhIWzrLpnYc6J56S1bP-8yTLeP5wOX1",
            DriveLinks.fileId("https://drive.google.com/file/d/1JhhIWzrLpnYc6J56S1bP-8yTLeP5wOX1/view"));
        eq("is-file", true, DriveLinks.isDriveFileUrl(
            "https://drive.google.com/file/d/1JhhIWzrLpnYc6J56S1bP-8yTLeP5wOX1/view?usp=drivesdk"));
        eq("folder-not-file", false, DriveLinks.isDriveFileUrl(
            "https://drive.google.com/drive/folders/1JhhIWzrLpnYc6J56S1bP-8yTLeP5wOX1"));
        eq("alternates", 5, DriveLinks.alternateUrls(
            "https://drive.google.com/file/d/1JhhIWzrLpnYc6J56S1bP-8yTLeP5wOX1/view").size());
        eq("meta-refresh",
            "https://drive.usercontent.google.com/download?id=X1234567890&confirm=t",
            DriveLinks.confirmUrlFromHtml(
              "<meta http-equiv=\"refresh\" content=\"0; url=https://drive.usercontent.google.com/download?id=X1234567890&amp;confirm=t\">",
              "https://drive.google.com/uc?id=X1234567890"));
        eq("usercontent-id", "AbC1234567890xyz", DriveLinks.fileId(
            "https://drive.usercontent.google.com/download?id=AbC1234567890xyz&export=download"));
        eq("usercontent-no-confirm-normalized",
            "https://drive.usercontent.google.com/download?id=AbC1234567890xyz&export=download&confirm=t",
            DriveLinks.directDownloadUrl(
              "https://drive.usercontent.google.com/download?id=AbC1234567890xyz&export=download"));
        eq("authuser-preserved",
            "https://drive.usercontent.google.com/download?id=AbC1234567890xyz&export=download&confirm=t&authuser=1",
            DriveLinks.directDownloadUrl(
              "https://drive.google.com/file/d/AbC1234567890xyz/view?authuser=1"));
        eq("alternates-authuser", true, DriveLinks.alternateUrls(
            "https://drive.google.com/file/d/AbC1234567890xyz/view")
            .toString().contains("authuser=0"));
        String json = "{\"downloadUrl\":\"https:\\/\\/drive.usercontent.google.com\\/download?id=X1234567890\\u0026export=download\\u0026confirm=t\\u0026uuid=zz\"}";
        eq("interstitial-json",
            "https://drive.usercontent.google.com/download?id=X1234567890&export=download&confirm=t&uuid=zz",
            DriveLinks.confirmUrlFromHtml(json,
              "https://drive.google.com/uc?id=X1234567890"));
        String form2 = "<form action=\"/uc?export=download\" method=\"get\">"
            + "<input value=\"FILEID123456\" name=\"id\" type=\"hidden\">"
            + "<input value=\"t\" name=\"confirm\" type=\"hidden\"></form>";
        eq("interstitial-form-value-first",
            "https://drive.google.com/uc?export=download&id=FILEID123456&confirm=t",
            DriveLinks.confirmUrlFromHtml(form2,
              "https://drive.google.com/uc?id=FILEID123456"));
        eq("suggested-apk-kept", "MuseLEHA-1.9.1.apk",
            DriveLinks.suggestedName(
              "https://drive.google.com/file/d/AbC1234567890xyz/view",
              "MuseLEHA-1.9.1.apk"));
        eq("suggested-view-dropped", "null", String.valueOf(
            DriveLinks.suggestedName(
              "https://drive.google.com/file/d/AbC1234567890xyz/view",
              "view")));
        eq("suggested-url-dropped", "null", String.valueOf(
            DriveLinks.suggestedName(
              "https://drive.google.com/file/d/AbC1234567890xyz/view",
              "https://drive.google.com/file/d/AbC1234567890xyz/view")));
        eq("login-url", true, DriveLinks.isLoginUrl(
            "https://accounts.google.com/ServiceLogin?continue=x"));
        System.out.println("DriveLinksTest: " + passed + "/" + passed + " PASS");
    }
}
