package app.lattice;

import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Test APK only: discoverable by the actual system picker, exposing two fixed read-only documents. */
public final class Phase3DocumentsProvider extends DocumentsProvider {
    private static final String[] ROOT_COLUMNS = {Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_TITLE, Root.COLUMN_SUMMARY, Root.COLUMN_FLAGS, Root.COLUMN_MIME_TYPES, Root.COLUMN_ICON};
    private static final String[] DOCUMENT_COLUMNS = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS, Document.COLUMN_SIZE};

    @Override public boolean onCreate() { return true; }

    @Override public Cursor queryRoots(String[] projection) {
        String[] columns = projection != null ? projection : ROOT_COLUMNS;
        MatrixCursor cursor = new MatrixCursor(columns);
        Object[] row = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) {
            if (Root.COLUMN_ROOT_ID.equals(columns[i])) row[i] = "phase3-synthetic-root";
            else if (Root.COLUMN_DOCUMENT_ID.equals(columns[i])) row[i] = "root";
            else if (Root.COLUMN_TITLE.equals(columns[i])) row[i] = "Phase3 synthetic files";
            else if (Root.COLUMN_SUMMARY.equals(columns[i])) row[i] = "Two fixed test documents only";
            else if (Root.COLUMN_FLAGS.equals(columns[i])) row[i] = Root.FLAG_LOCAL_ONLY;
            else if (Root.COLUMN_MIME_TYPES.equals(columns[i])) row[i] = "text/plain\nimage/png";
            else if (Root.COLUMN_ICON.equals(columns[i])) row[i] = android.R.drawable.ic_menu_save;
        }
        cursor.addRow(row);
        return cursor;
    }

    @Override public Cursor queryDocument(String id, String[] projection) throws FileNotFoundException {
        MatrixCursor cursor = new MatrixCursor(projection != null ? projection : DOCUMENT_COLUMNS);
        include(cursor,id);
        return cursor;
    }

    @Override public Cursor queryChildDocuments(String parent, String[] projection, String order) throws FileNotFoundException {
        if (!"root".equals(parent)) throw new FileNotFoundException("Unknown synthetic directory");
        MatrixCursor cursor = new MatrixCursor(projection != null ? projection : DOCUMENT_COLUMNS);
        include(cursor,"first"); include(cursor,"second"); include(cursor,"phase4-image");
        return cursor;
    }

    private static String[] document(String id) throws FileNotFoundException {
        if ("first".equals(id)) return new String[]{"phase3-first.txt", "Synthetic attachment A"};
        if ("second".equals(id)) return new String[]{"phase3-second.txt", "Synthetic attachment B"};
        if ("phase4-image".equals(id)) return new String[]{"phase4-synthetic.png", ""};
        throw new FileNotFoundException("Unknown synthetic document");
    }

    private static void include(MatrixCursor cursor, String id) throws FileNotFoundException {
        boolean root = "root".equals(id);
        String[] doc = root ? new String[]{"Phase3 synthetic files", ""} : document(id);
        String[] columns = cursor.getColumnNames();
        Object[] row = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) {
            if (Document.COLUMN_DOCUMENT_ID.equals(columns[i])) row[i] = id;
            else if (Document.COLUMN_DISPLAY_NAME.equals(columns[i])) row[i] = doc[0];
            else if (Document.COLUMN_MIME_TYPE.equals(columns[i])) row[i] = root ? Document.MIME_TYPE_DIR : "phase4-image".equals(id) ? "image/png" : "text/plain";
            else if (Document.COLUMN_FLAGS.equals(columns[i])) row[i] = 0;
            else if (Document.COLUMN_SIZE.equals(columns[i])) row[i] = (long) doc[1].getBytes(StandardCharsets.UTF_8).length;
        }
        cursor.addRow(row);
    }

    @Override public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal signal) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Synthetic documents are read-only");
        if (signal != null) signal.throwIfCanceled();
        String[] doc = document(id);
        if (getContext() == null) throw new FileNotFoundException("No test provider context");
        File file = new File(getContext().getCacheDir(),"picker-" + doc[0]);
        try (FileOutputStream out = new FileOutputStream(file)) {
            if ("phase4-image".equals(id)) {
                android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(640,480,android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
                canvas.drawColor(android.graphics.Color.WHITE);
                android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                paint.setColor(android.graphics.Color.BLUE); paint.setTextSize(40);
                canvas.drawText("PHASE 4 PICKER",50,200,paint);
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out); bitmap.recycle();
            } else out.write(doc[1].getBytes(StandardCharsets.UTF_8));
        } catch (IOException failure) { throw new FileNotFoundException("Cannot prepare synthetic document"); }
        return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
    }
}
