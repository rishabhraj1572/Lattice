package app.lattice;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Test-APK-only provider. Java keeps its separate process independent of target APK libraries. */
public final class Phase3AttachmentProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }
    private String[] document(Uri uri) throws FileNotFoundException {
        String key = uri.getLastPathSegment();
        if ("first".equals(key)) return new String[]{"phase3-first.txt", "Synthetic attachment A"};
        if ("second".equals(key)) return new String[]{"phase3-second.txt", "Synthetic attachment B"};
        if ("phase4-slow".equals(key)) return new String[]{"phase4-slow.txt", ""};
        throw new FileNotFoundException("Unknown synthetic document");
    }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        final String[] doc;
        try { doc = document(uri); } catch (FileNotFoundException ex) { throw new IllegalArgumentException(ex); }
        String[] columns = projection != null ? projection : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(columns);
        Object[] row = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(columns[i])) row[i] = doc[0];
            else if (OpenableColumns.SIZE.equals(columns[i])) row[i] = (long) doc[1].getBytes(StandardCharsets.UTF_8).length;
        }
        cursor.addRow(row);
        return cursor;
    }
    @Override public String getType(Uri uri) { return "text/plain"; }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Synthetic documents are read-only");
        String[] doc = document(uri);
        if ("phase4-slow".equals(uri.getLastPathSegment())) {
            try {
                ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
                new Thread(() -> {
                    try (FileOutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])) {
                        byte[] bytes = new byte[32*1024]; java.util.Arrays.fill(bytes,(byte)'P');
                        for (int i = 0; i < 32; i++) { out.write(bytes); Thread.sleep(30); }
                    } catch (IOException | InterruptedException ignored) { }
                },"phase4-synthetic-slow-read").start();
                return pipe[0];
            } catch (IOException ex) { throw new FileNotFoundException("Cannot open synthetic pipe"); }
        }
        if (getContext() == null) throw new FileNotFoundException("No test provider context");
        File file = new File(getContext().getCacheDir(), doc[0]);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(doc[1].getBytes(StandardCharsets.UTF_8));
        } catch (IOException ex) { throw new FileNotFoundException("Cannot prepare synthetic document"); }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
}
