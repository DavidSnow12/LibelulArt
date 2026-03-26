package com.animation.libelulart.test;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

public class TestContentProvider extends ContentProvider {

    private static final String ROOT_ID = "root";
    private static final String ROOT_DIR_NAME = "test-documents-root";
    private static final String FAIL_OPEN_SEGMENT = "__fail_open__";

    @Override
    public boolean onCreate() {
        File root = rootDir();
        if (!root.exists()) {
            root.mkdirs();
        }
        return true;
    }

    @Nullable
    @Override
    public Cursor query(@NonNull Uri uri, @Nullable String[] projection, @Nullable String selection, @Nullable String[] selectionArgs, @Nullable String sortOrder) {
        return null;
    }

    @Nullable
    @Override
    public String getType(@NonNull Uri uri) {
        return mimeTypeFor(requireFile(documentIdFromUri(uri)));
    }

    @Nullable
    @Override
    public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) {
        return null;
    }

    @Override
    public int delete(@NonNull Uri uri, @Nullable String selection, @Nullable String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(@NonNull Uri uri, @Nullable ContentValues values, @Nullable String selection, @Nullable String[] selectionArgs) {
        return 0;
    }

    @Nullable
    @Override
    public ParcelFileDescriptor openFile(@NonNull Uri uri, @NonNull String mode) throws FileNotFoundException {
        String documentId = documentIdFromUri(uri);
        File file = requireFile(documentId);
        if (documentId.contains(FAIL_OPEN_SEGMENT)) {
            throw new FileNotFoundException("Simulated write failure for " + documentId);
        }
        if (TestProviderConfig.shouldFailOnOpen(documentId, file.getName())) {
            throw new FileNotFoundException("Simulated write failure for " + documentId);
        }
        if (file.equals(rootDir()) || file.isDirectory()) {
            throw new FileNotFoundException("Cannot open directory " + documentId);
        }
        if (!file.exists()) {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            try {
                file.createNewFile();
            } catch (IOException error) {
                throw new FileNotFoundException(error.getMessage());
            }
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode));
    }

    private File rootDir() {
        File dir = getContext().getExternalFilesDir(ROOT_DIR_NAME);
        if (dir == null) {
            dir = getContext().getDir(ROOT_DIR_NAME, android.content.Context.MODE_PRIVATE);
        }
        return dir;
    }

    private String documentIdFromUri(Uri uri) {
        java.util.List<String> segments = uri.getPathSegments();
        if (segments.isEmpty()) return ROOT_ID;
        String first = segments.get(0);
        if ("tree".equals(first)) {
            return segments.size() > 1 ? segments.get(1) : ROOT_ID;
        }
        if ("document".equals(first)) {
            return segments.size() > 1 ? Uri.decode(segments.get(1)) : ROOT_ID;
        }
        return ROOT_ID;
    }

    private File requireFile(String documentId) {
        File root = rootDir();
        File file;
        if (ROOT_ID.equals(documentId)) {
            file = root;
        } else {
            String relative = documentId.replace(ROOT_ID + "/", "").replace('/', File.separatorChar);
            file = new File(root, relative);
        }
        try {
            File canonical = file.getCanonicalFile();
            if (!canonical.getPath().startsWith(root.getCanonicalPath())) {
                throw new IllegalArgumentException("Document escapes provider root: " + documentId);
            }
            return canonical;
        } catch (IOException error) {
            throw new IllegalStateException(error);
        }
    }

    private String mimeTypeFor(File file) {
        if (file.isDirectory()) return "vnd.android.document/directory";
        String name = file.getName().toLowerCase();
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".gif")) return "image/gif";
        if (name.endsWith(".mp4")) return "video/mp4";
        return "application/octet-stream";
    }
}
