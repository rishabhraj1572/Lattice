package app.lattice;

import android.content.Intent;
import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.Manifest;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.speech.RecognitionService;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import java.util.ArrayList;
import java.util.Collections;

/** Test APK only. Real Android recognition Binder; fixed synthetic callbacks, no audio capture. */
public final class Phase3SpeechService extends RecognitionService {
    private static final Object LOCK = new Object();
    private static Callback active, closed;
    private static Phase3SpeechService activeService;
    private static int starts, stops, cancels, callbackErrors, destroys, unbinds;
    private static int startImportance, startAudioOp, startPermission;
    private static boolean preferOffline, partialResults, hasLanguage;

    @Override protected void onStartListening(Intent intent, Callback callback) {
        ActivityManager.RunningAppProcessInfo process = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(process);
        synchronized (LOCK) {
            startImportance = process.importance;
            startAudioOp = getSystemService(AppOpsManager.class).checkOpNoThrow(AppOpsManager.OPSTR_RECORD_AUDIO,android.os.Process.myUid(),getPackageName());
            startPermission = checkSelfPermission(Manifest.permission.RECORD_AUDIO);
            active = callback;
            activeService = this;
            starts++;
            preferOffline = intent.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false);
            partialResults = intent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            String language = intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE);
            hasLanguage = language != null && !language.isEmpty();
        }
    }
    @Override protected void onStopListening(Callback callback) {
        synchronized (LOCK) { stops++; }
        // Deliberately hold the result: Stop is not Cancel and must show Transcribing.
    }
    @Override protected void onCancel(Callback callback) {
        synchronized (LOCK) {
            cancels++;
            closed = callback;
            if (active == callback) { active = null; activeService = null; }
        }
    }
    @Override public boolean onUnbind(Intent intent) {
        synchronized (LOCK) {
            unbinds++;
            if (activeService == this) { if (active != null) closed = active; active = null; activeService = null; }
        }
        return super.onUnbind(intent);
    }
    @Override public void onDestroy() {
        synchronized (LOCK) {
            destroys++;
            if (activeService == this) { if (active != null) closed = active; active = null; activeService = null; }
        }
        super.onDestroy();
    }
    static Bundle control(String method) {
        if (!"stats".equals(method)) new Handler(Looper.getMainLooper()).post(() -> dispatch(method));
        synchronized (LOCK) {
            Bundle out = new Bundle();
            out.putInt("starts", starts); out.putInt("stops", stops);
            out.putInt("cancels", cancels); out.putInt("callbackErrors", callbackErrors);
            out.putInt("destroys", destroys); out.putInt("unbinds", unbinds);
            out.putInt("startImportance", startImportance); out.putInt("startAudioOp", startAudioOp); out.putInt("startPermission", startPermission);
            out.putBoolean("hostForeground", Phase3SpeechHostActivity.foregroundActive);
            out.putBoolean("active", active != null); out.putBoolean("preferOffline", preferOffline);
            out.putBoolean("partialResults", partialResults); out.putBoolean("hasLanguage", hasLanguage);
            return out;
        }
    }
    private static void dispatch(String method) {
        final Callback callback;
        synchronized (LOCK) {
            if ("reset".equals(method)) {
                active = null; closed = null; activeService = null; starts = stops = cancels = callbackErrors = destroys = unbinds = 0;
                startImportance = startAudioOp = startPermission = -1;
                preferOffline = partialResults = hasLanguage = false;
                return;
            }
            callback = method.startsWith("late-") ? closed : active;
        }
        if (callback == null) return;
        try {
            switch (method) {
                case "ready": callback.readyForSpeech(new Bundle()); break;
                case "levels":
                    for (int i = 0; i < 40; i++) callback.rmsChanged(-2f + (i % 8) * 2f);
                    break;
                case "nonfinite":
                    callback.rmsChanged(Float.NaN);
                    callback.rmsChanged(Float.POSITIVE_INFINITY);
                    callback.rmsChanged(Float.NEGATIVE_INFINITY);
                    break;
                case "end": callback.endOfSpeech(); break;
                case "result": callback.results(result("synthetic dictation")); break;
                case "partial": callback.partialResults(result("ignored synthetic partial")); break;
                case "late-result": callback.results(result("stale synthetic result")); break;
                case "error": callback.error(SpeechRecognizer.ERROR_NETWORK); break;
                case "late-error": callback.error(SpeechRecognizer.ERROR_NETWORK); break;
                default: throw new IllegalArgumentException("Unknown synthetic speech command");
            }
        } catch (RemoteException ex) {
            synchronized (LOCK) { callbackErrors++; }
        }
    }
    private static Bundle result(String text) {
        Bundle bundle = new Bundle();
        bundle.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, new ArrayList<>(Collections.singletonList(text)));
        return bundle;
    }
}
