package com.example;

import android.webkit.JavascriptInterface;
import androidx.annotation.NonNull;

/**
 * Safe JavaScript bridge exposing zero-permission Storage Access Framework backup export
 * to the bundled offline TimeFlow web application.
 */
public final class TimeFlowBridge {

    public interface BackupExportHandler {
        void onExportBackup(@NonNull String jsonContent, @NonNull String suggestedFileName);
    }

    private final BackupExportHandler exportHandler;

    public TimeFlowBridge(@NonNull BackupExportHandler exportHandler) {
        this.exportHandler = exportHandler;
    }

    @JavascriptInterface
    public void exportBackup(String jsonContent, String suggestedFileName) {
        if (jsonContent == null || jsonContent.isEmpty()) {
            return;
        }
        String safeName = sanitizeFileName(suggestedFileName);
        exportHandler.onExportBackup(jsonContent, safeName);
    }

    @NonNull
    static String sanitizeFileName(String rawName) {
        if (rawName == null || rawName.trim().isEmpty()) {
            return "timeflow-backup.json";
        }
        String cleaned = rawName.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (!cleaned.endsWith(".json")) {
            cleaned = cleaned + ".json";
        }
        return cleaned;
    }
}
