package org.telegram.messenger;

import android.app.backup.BackupAgentHelper;
import android.app.backup.BackupManager;
import android.app.backup.SharedPreferencesBackupHelper;

public class BackupAgent extends BackupAgentHelper {

    private static BackupManager backupManager;

    @Override
    public void onCreate() {
        // Stage 2 audit (needs-device-verify): upstream key-value backup explicitly includes
        // "saved_tokens" (TL_auth_loggedOut) and "saved_tokens_login" (future_auth_token).
        // Auto Backup exclusions are declared in res/xml/backup_rules.xml and data_extraction_rules.xml,
        // but BackupAgentHelper bypasses those rules for key-value backup when android:allowBackup="true".
        SharedPreferencesBackupHelper helper = new SharedPreferencesBackupHelper(this, "saved_tokens", "saved_tokens_login");
        addHelper("prefs", helper);
    }

    public static void requestBackup() {
        if (backupManager == null) {
            backupManager = new BackupManager(ApplicationLoader.applicationContext);
        }
        backupManager.dataChanged();
    }
}
