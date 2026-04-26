package com.example.inventoryapp;

import android.app.Application;

import com.example.inventoryapp.data.AppDatabase;
import com.example.inventoryapp.repository.InventoryRepository;
import com.example.inventoryapp.repository.RemoteInventoryRepository;
import com.example.inventoryapp.repository.RemoteUserRepository;
import com.example.inventoryapp.repository.UserRepository;
import com.example.inventoryapp.security.Session;
import com.example.inventoryapp.server.InventoryServer;

/**
 * Application-scoped service container.
 *
 * <h2>What changed in Module Five</h2>
 *
 * <p>In Milestones Two and Three this class constructed two
 * Room-backed repositories and handed them to the activities. The
 * Module Five enhancement keeps the same shape — the activities still
 * receive {@link InventoryRepository} and {@link UserRepository}
 * instances and have no idea what is behind them — but the wiring
 * underneath is rebuilt around the new server-mediated architecture:</p>
 *
 * <ol>
 *   <li>A single {@link Session} object is constructed at process
 *       startup and shared across the server and the rest of the app.
 *       It tracks who is currently logged in.</li>
 *
 *   <li>An {@link InventoryServer} is constructed with handles to the
 *       three DAOs and the session. This object plays the role a
 *       Firestore project would have played in the original plan:
 *       authentication, role-based access control, audit logging, and
 *       all mutating writes flow through it.</li>
 *
 *   <li>{@link RemoteInventoryRepository} and {@link RemoteUserRepository}
 *       are constructed in front of the server. They implement the
 *       same M2 interfaces, so the activities are unchanged.</li>
 * </ol>
 *
 * <p>The DAOs are no longer handed directly to the repositories. Only
 * the server holds DAO references for writes. The read DAO is shared
 * with {@link RemoteInventoryRepository} so that LiveData observers in
 * the UI keep working — local SQLite is the read cache and the server
 * is the write authority. This is the offline-first pattern named in
 * the Module One plan.</p>
 *
 * <p>The {@link Session} is exposed via {@link #getSession()} so
 * activities can ask the UI-side question "should I show the Delete
 * button to this user". The server still re-checks role on the actual
 * mutation, so a UI that gets it wrong cannot defeat authorization.</p>
 */
public class InventoryApplication extends Application {

    private InventoryRepository inventoryRepository;
    private UserRepository userRepository;
    private Session session;

    @Override
    public void onCreate() {
        super.onCreate();
        AppDatabase db = AppDatabase.getInstance(this);
        session = new Session();
        // The Kotlin constructor declares default values for executor,
        // passwordIterations, and clock. With @JvmOverloads on the
        // Kotlin side, this 4-arg form picks up the production defaults
        // (single-thread executor, OWASP-floor iteration count, real
        // wall clock). Tests construct the full 7-arg form to inject
        // a DirectExecutor and a fake clock.
        InventoryServer server = new InventoryServer(
                db.userDao(),
                db.inventoryDao(),
                db.auditDao(),
                session
        );
        inventoryRepository = new RemoteInventoryRepository(server, db.inventoryDao());
        userRepository = new RemoteUserRepository(server);
    }

    public InventoryRepository getInventoryRepository() {
        return inventoryRepository;
    }

    public UserRepository getUserRepository() {
        return userRepository;
    }

    /**
     * Currently authenticated user, or null if no one is logged in.
     * Activities use this for UI-side affordance only (e.g. hiding the
     * Delete button from a CLERK). The server re-checks role on every
     * mutation, so this is advisory, not authoritative.
     */
    public Session getSession() {
        return session;
    }
}
