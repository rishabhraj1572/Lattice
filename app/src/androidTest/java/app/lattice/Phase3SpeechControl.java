package app.lattice;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/** Fixed commands only; packaged solely in the test APK. No files, audio, credentials or network. */
public final class Phase3SpeechControl extends ContentProvider {
    @Override public boolean onCreate() { return true; }
    @Override public Bundle call(String method, String arg, Bundle extras) {
        switch (method) {
            case "stop-host":
                getContext().stopService(new Intent(getContext(),Phase3SpeechHostActivity.MicrophoneCapabilityService.class));
                return new Bundle();
            case "stats": case "reset": case "ready": case "levels": case "nonfinite":
            case "end": case "result": case "partial": case "late-result": case "error": case "late-error":
                return Phase3SpeechService.control(method);
            default: throw new IllegalArgumentException("Unknown synthetic speech command");
        }
    }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) { throw new UnsupportedOperationException(); }
    @Override public String getType(Uri uri) { throw new UnsupportedOperationException(); }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
}
