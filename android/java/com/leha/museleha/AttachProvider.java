/*
 * MuseLEHA - Copyright Le Ha
 * SPDX-License-Identifier: Apache-2.0
 */
package com.leha.museleha;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Serves scheduled-job attachment files (files/jobs/<jobId>/<name>) as
 * content:// URIs so the automation run can hand them to Muse's upload
 * file chooser. Read-only, not exported, path locked to files/jobs/.
 */
public class AttachProvider extends ContentProvider {
    public static final String AUTHORITY = "com.leha.museleha.attach";

    public static Uri uriFor(Jobs.Attachment at) {
        // stored = jobs/<jobId>/<name>
        String[] parts = at.stored.split("/", 3);
        Uri.Builder b = new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY);
        for (String part : parts) b.appendPath(part);
        return b.build();
    }

    private File resolve(Uri uri) throws FileNotFoundException {
        File base = new File(getContext().getFilesDir(), "jobs");
        File f = new File(getContext().getFilesDir(), uri.getPath());
        try {
            String basePath = base.getCanonicalPath();
            String path = f.getCanonicalPath();
            if (!path.startsWith(basePath + File.separator)) {
                throw new FileNotFoundException("outside jobs dir");
            }
            return new File(path);
        } catch (java.io.IOException e) {
            throw new FileNotFoundException(e.getMessage());
        }
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        try {
            File f = resolve(uri);
            MatrixCursor cursor = new MatrixCursor(
                    new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            cursor.addRow(new Object[]{f.getName(), f.length()});
            return cursor;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public String getType(Uri uri) {
        String name = uri.getLastPathSegment();
        String ext = name != null && name.contains(".")
                ? name.substring(name.lastIndexOf('.') + 1).toLowerCase() : "";
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return mime != null ? mime : "application/octet-stream";
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode)
            throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("read-only");
        return ParcelFileDescriptor.open(resolve(uri),
                ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection,
                      String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
