package com.aft.tracker

import org.junit.Assert.*
import org.junit.Test

class BackupHealthTest {
    @Test fun `successful backup metadata does not itself dirty the backup`() {
        val data = AppData()
        val hash = backupFingerprint(data)
        val saved = data.copy(training = data.training.copy(lastBackupAt = 123, lastBackupFingerprint = hash), achievementPreferences = data.achievementPreferences.copy(firstBackupAt = 123))
        assertEquals(hash, backupFingerprint(saved))
        assertEquals(BackupHealth.NEVER, backupHealth(data, hash))
        assertEquals(BackupHealth.CURRENT, backupHealth(saved, backupFingerprint(saved)))
        assertEquals(BackupHealth.UNKNOWN, backupHealth(saved.copy(training = saved.training.copy(lastBackupFingerprint = null)), hash))
        assertEquals(saved, DataCodec.decode(DataCodec.encode(saved)))
    }
    @Test fun `study only edits deletions and settings changes need another backup`() {
        val data = AppData()
        val saved = data.copy(training = data.training.copy(lastBackupAt = 123, lastBackupFingerprint = backupFingerprint(data)))
        val changed = saved.copy(personal = PersonalTools(targets = listOf(TargetDate("Test", "2027-01-01", "target"))))
        assertEquals(BackupHealth.CHANGED, backupHealth(changed, backupFingerprint(changed)))
        assertTrue(backupDue(changed.copy(training = changed.training.copy(lastBackupAt = null))))
        assertNotEquals(backupFingerprint(saved), backupFingerprint(saved.copy(manual = ManualPreferences(notes = "New note"))))
        assertEquals(BackupHealth.CURRENT, backupHealth(saved, backupFingerprint(changed.copy(personal = PersonalTools()))))
    }
    @Test fun `showing the badge a backup unlocks does not make that backup stale`() {
        val hash = backupFingerprint(AppData())
        val saved = AppData(training = AppData().training.copy(lastBackupAt = 123, lastBackupFingerprint = hash),
            achievementPreferences = AchievementPreferences(initialized = true, seenIds = setOf("backup"), firstBackupAt = 123))
        assertEquals(BackupHealth.CURRENT, backupHealth(saved, backupFingerprint(saved)))
    }
    @Test fun `canonical fingerprint is independent of map insertion order`() {
        val original = AppData()
        val reordered = original.copy(manual = original.manual.copy(checklists = original.manual.checklists.entries.reversed().associate { it.toPair() }))
        assertEquals(backupFingerprint(original), backupFingerprint(reordered))
    }
}
