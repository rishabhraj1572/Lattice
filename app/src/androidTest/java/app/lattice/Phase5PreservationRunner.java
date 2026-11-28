package app.lattice;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import android.os.Process;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.json.JSONObject;

/** No AndroidX, Kotlin, application classes or credential export. Verify only:
 * never captures/replaces the pre-install private baseline or launches an Activity. */
public final class Phase5PreservationRunner extends Instrumentation {
    private Bundle arguments;

    @Override public void onCreate(Bundle args) {
        arguments = args;
        super.onCreate(args);
        start();
    }

    private static String read(File file) throws Exception {
        try (FileInputStream input = new FileInputStream(file)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String sha(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[32768];
            int n;
            while ((n = input.read(buffer)) != -1) digest.update(buffer, 0, n);
        }
        StringBuilder value = new StringBuilder();
        for (byte b : digest.digest()) value.append(String.format("%02x", b));
        return value.toString();
    }

    private static void files(File root, File dir, JSONObject hashes) throws Exception {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File file : children) {
            if (file.isDirectory()) files(root, file, hashes);
            else if (file.isFile()) hashes.put(root.toURI().relativize(file.toURI()).getPath(), sha(file));
        }
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context context = getTargetContext();
            if (!"app.lattice".equals(context.getPackageName()) || arguments == null ||
                    !"verify".equals(arguments.getString("phase5Preservation"))) {
                throw new IllegalStateException("Production verify opt-in required");
            }
            JSONObject before = new JSONObject(read(new File(context.getFilesDir(), "phase5-preservation-snapshot.json")));
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            File root = new File(context.getFilesDir(), "attachment-drafts");
            JSONObject current = new JSONObject();
            files(root, root, current);
            JSONObject old = before.getJSONObject("attachments");
            boolean sameFiles = old.length() == current.length();
            java.util.Iterator<String> keys = old.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                sameFiles &= current.has(key) && old.getString(key).equals(current.optString(key));
            }
            boolean uid = before.getInt("uid") == Process.myUid();
            boolean install = before.getLong("firstInstallTime") == info.firstInstallTime;
            boolean preferences = before.getString("preferences").equals(sha(new File(context.getFilesDir(), "datastore/lattice.preferences_pb")));
            boolean passed = uid && install && preferences && sameFiles;
            JSONObject report = new JSONObject().put("kind", "in-place-installed-state-witness")
                    .put("runner", "android-sdk-only").put("stage", "after")
                    .put("versionName", info.versionName).put("versionCode", info.getLongVersionCode())
                    .put("uid", Process.myUid()).put("sameUid", uid).put("sameFirstInstallTime", install)
                    .put("preferencesByteIdentical", preferences).put("preparedFilesByteIdentical", sameFiles)
                    .put("preparedFileCount", current.length()).put("credentialsExported", false)
                    .put("serverMutations", 0).put("passed", passed)
                    .put("scope", "Phase 5 pre-install capture only; not pre-Quick-Boot historical state");
            File output = new File(context.getExternalFilesDir(null), "phase5-installed-state");
            if (!output.isDirectory() && !output.mkdirs()) throw new IllegalStateException("Report directory unavailable");
            File target = new File(output, "after-sdk.json");
            if (!target.createNewFile()) throw new IllegalStateException("Refusing to replace an existing witness report");
            try (FileOutputStream stream = new FileOutputStream(target)) {
                stream.write(report.toString().getBytes(StandardCharsets.UTF_8));
            }
            result.putString("stream", "SDK preservation verification: " + (passed ? "PASS" : "FAIL") + "\n");
            result.putBoolean("passed", passed);
            finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
        } catch (Exception error) {
            // No exception message: file paths or private data must not escape.
            result.putString("stream", "SDK preservation runner failed: " + error.getClass().getSimpleName() + "\n");
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}
