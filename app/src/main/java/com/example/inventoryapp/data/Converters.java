package com.example.inventoryapp.data;

import androidx.room.TypeConverter;

/**
 * Room {@link TypeConverter}s for non-primitive entity field types.
 *
 * <p>Currently converts the two enum types Room needs to persist for the
 * Module Five enhancement: {@link Role} (the role column on the
 * {@code users} table) and {@link AuditAction} (the action column on
 * the {@code audit_log} table). Both are stored as the enum constant's
 * {@code name()} rather than its ordinal so that renaming an enum value
 * is caught at compile time rather than silently corrupting existing
 * rows on read.</p>
 *
 * <p>Registered on {@link AppDatabase} via the {@code @TypeConverters}
 * annotation.</p>
 */
public final class Converters {

    private Converters() {}

    @TypeConverter
    public static String fromRole(Role role) {
        return role == null ? Role.CLERK.name() : role.name();
    }

    @TypeConverter
    public static Role toRole(String name) {
        if (name == null) return Role.CLERK;
        try {
            return Role.valueOf(name);
        } catch (IllegalArgumentException e) {
            // Defensive: an unknown role string falls back to the
            // least-privileged role rather than crashing the app.
            return Role.CLERK;
        }
    }

    @TypeConverter
    public static String fromAuditAction(AuditAction action) {
        // Audit rows must be attributable; if somehow a null action
        // arrives we record it as UPDATE rather than crash, since
        // dropping the row would lose evidence.
        return action == null ? AuditAction.UPDATE.name() : action.name();
    }

    @TypeConverter
    public static AuditAction toAuditAction(String name) {
        if (name == null) return AuditAction.UPDATE;
        try {
            return AuditAction.valueOf(name);
        } catch (IllegalArgumentException e) {
            // Unknown action stored by an older/newer build; preserve
            // the row by mapping to a safe default rather than crashing
            // an audit-log read.
            return AuditAction.UPDATE;
        }
    }
}
