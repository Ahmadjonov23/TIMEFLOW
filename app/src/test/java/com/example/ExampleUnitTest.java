package com.example;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ExampleUnitTest {

    @Test
    public void sanitizeFileName_enforcesSafeJsonExtension() {
        assertEquals("timeflow-backup.json", TimeFlowBridge.sanitizeFileName(null));
        assertEquals("timeflow-backup.json", TimeFlowBridge.sanitizeFileName("   "));
        assertEquals("kun-rejasi-backup.json", TimeFlowBridge.sanitizeFileName("kun-rejasi-backup.json"));
        assertEquals("my_backup_file.json", TimeFlowBridge.sanitizeFileName("my/backup:file"));
    }
}
