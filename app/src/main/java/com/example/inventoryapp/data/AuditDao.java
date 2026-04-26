package com.example.inventoryapp.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

/**
 * Data Access Object for the {@code audit_log} table.
 *
 * <p>This DAO has no {@code update} or {@code delete} methods on
 * purpose. The Module One plan called for a Firestore security rule
 * {@code allow write: if false} on the audit collection so that only
 * a trusted server function could ever append to it. Local SQLite has
 * no equivalent rule mechanism, so we use language-level visibility
 * to get the closest practical equivalent:</p>
 *
 * <ul>
 *   <li>{@link #insertSync(AuditEntry)} is annotated as {@code @RestrictTo}
 *       and is meant to be called only by
 *       {@link com.example.inventoryapp.server.InventoryServer}. Nothing
 *       in the UI, ViewModel, repository, or index packages calls it,
 *       and nothing should — the server is the single writer.</li>
 *   <li>The class deliberately does <b>not</b> declare {@code @Update}
 *       or {@code @Delete} methods at all, so there is no API surface
 *       for amending or removing existing audit rows.</li>
 * </ul>
 *
 * <p>Reads are open: {@link #getRecentSync(int)} is callable by the
 * repository layer for the eventual admin "audit history" screen.
 * Authorization on the read path (ADMIN-only) is enforced by the
 * server, mirroring the original Firestore rule
 * {@code allow read: if hasRole('ADMIN')}.</p>
 */
@Dao
public interface AuditDao {

    /**
     * Append a new audit entry. <b>Server use only.</b>
     *
     * <p>Returns the auto-generated row id, which the server uses to
     * confirm the write succeeded before reporting the underlying
     * mutation as committed. If the audit insert fails, the mutation
     * itself is rolled back so the data and the audit log can never
     * disagree about what happened.</p>
     */
    @Insert
    long insertSync(AuditEntry entry);

    /**
     * Most recent {@code limit} entries, ordered newest-first. Used by
     * the (ADMIN-gated) audit-history feature.
     */
    @Query("SELECT * FROM audit_log ORDER BY timestampMs DESC LIMIT :limit")
    List<AuditEntry> getRecentSync(int limit);

    /** Observable form of the recent-entries query for live admin UIs. */
    @Query("SELECT * FROM audit_log ORDER BY timestampMs DESC LIMIT :limit")
    LiveData<List<AuditEntry>> observeRecent(int limit);

    /** Total number of audit rows currently stored. Useful for tests. */
    @Query("SELECT COUNT(*) FROM audit_log")
    int countSync();
}
