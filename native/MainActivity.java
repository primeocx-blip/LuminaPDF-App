package com.luminapdf.reader;

import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.util.Base64;
import com.getcapacitor.BridgeActivity;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

public class MainActivity extends BridgeActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        handleShareIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleShareIntent(intent);
    }

    @SuppressWarnings("deprecation")
    private void handleShareIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        Uri pdfUri = null;

        if (Intent.ACTION_SEND.equals(action)) {
            pdfUri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        } else if (Intent.ACTION_VIEW.equals(action)) {
            pdfUri = intent.getData();
        }
        if (pdfUri == null) return;

        intent.setAction(null);
        final Uri targetUri = pdfUri;
        final String fileName = getFileNameFromUri(targetUri);

        new Thread(() -> {
            try (InputStream is = getContentResolver().openInputStream(targetUri);
                 ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {

                if (is == null) return;
                byte[] chunk = new byte[16384];
                int nRead;
                while ((nRead = is.read(chunk, 0, chunk.length)) != -1) {
                    buffer.write(chunk, 0, nRead);
                }

                final String base64 = Base64.encodeToString(buffer.toByteArray(), Base64.NO_WRAP);
                final String safeName = JSONObject.quote(fileName);
                deliverToWebViewWhenReady(safeName, base64, 0);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }).start();
    }

    private void deliverToWebViewWhenReady(String safeName, String base64, int attempt) {
        if (attempt > 25) return;
        Handler handler = new Handler(Looper.getMainLooper());
        handler.post(() -> {
            if (getBridge() == null || getBridge().getWebView() == null) {
                handler.postDelayed(() -> deliverToWebViewWhenReady(safeName, base64, attempt + 1), 250);
                return;
            }
            getBridge().getWebView().evaluateJavascript(
                "typeof window.receiveSharedPdfBase64 === 'function'",
                ready -> {
                    if ("true".equals(ready)) {
                        String js = "window.receiveSharedPdfBase64(" + safeName + ", '" + base64 + "');";
                        getBridge().getWebView().evaluateJavascript(js, null);
                    } else {
                        handler.postDelayed(() -> deliverToWebViewWhenReady(safeName, base64, attempt + 1), 250);
                    }
                }
            );
        });
    }

    private String getFileNameFromUri(Uri uri) {
        String result = "Shared.pdf";
        if ("content".equals(uri.getScheme())) {
            try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (idx >= 0) result = cursor.getString(idx);
                }
            } catch (Exception ignored) {}
        }
        if (result == null || result.trim().isEmpty()) {
            String path = uri.getPath();
            if (path != null) {
                int cut = path.lastIndexOf('/');
                if (cut != -1) result = path.substring(cut + 1);
            }
        }
        return result;
    }
}
