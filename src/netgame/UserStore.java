/*
 * Student Registration Numbers:
 * CSY23106
 * CSY23094
 * CSY24117
 */

package netgame;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Thread-safe persistent storage for registered users.

 * This class maintains an in-memory map of users and persists it to disk.
 * Concurrency is handled using a read-write lock:
 * - Multiple readers can access user data concurrently.
 * - Writers (register/stats updates/save/load) require exclusive access.

 * Storage format:
 * One user per line, fields separated by '|':
 * username|passwordHash|name|email|nickname|wins|losses|draws

 * This plain-text format is simple, dependency-free, and easy to inspect/debug.
 */
public class UserStore {

    // Path to the persistent storage file.
    private final Path filePath;

    // In-memory user table: username -> User.
    private final Map<String, User> users = new HashMap<>();

    // Read-write lock to protect 'users' map and file IO operations.
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    /**
     * Creates a new UserStore backed by the given file path.
     * Immediately loads any existing users from disk.

     * @param filePath location of the user storage file
     */
    public UserStore(Path filePath) {
        this.filePath = filePath;
        load();
    }

    /**
     * Returns the user object for a username, or null if not found.
     * Uses the read lock because it does not modify state.

     * @param username target username
     * @return User instance or null
     */
    public User getUser(String username) {
        lock.readLock().lock();
        try {
            return users.get(username);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Authenticates an existing user by username and password.
     * Uses the read lock, as it does not modify stored users.

     * @param username username provided by client
     * @param password plain text password provided by client
     * @return User object if credentials are valid, otherwise null
     */
    public User authenticate(String username, String password) {
        lock.readLock().lock();
        try {
            User u = users.get(username);
            if (u == null) return null;

            // Verify password against the stored salted hash.
            return PasswordUtil.verify(password, u.passwordHash) ? u : null;
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Registers a new user.
     * Uses the write lock because it modifies the in-memory map and writes to disk.

     * Behavior:
     * - Returns null if username already exists.
     * - Otherwise creates a new User with 0 stats and persists the updated map.

     * @param username unique username
     * @param password plain text password (will be hashed and salted)
     * @param name user's name
     * @param email user's email
     * @param nickname optional nickname
     * @return created User or null if username already exists
     * @throws IOException if saving fails
     */
    public User register(String username,
                         String password,
                         String name,
                         String email,
                         String nickname) throws IOException {

        lock.writeLock().lock();
        try {
            // Prevent duplicate registrations.
            if (users.containsKey(username)) return null;

            // Store only the salted hash, never the plain password.
            User u = new User(
                    username,
                    PasswordUtil.hash(password),
                    name,
                    email,
                    nickname,
                    0, 0, 0
            );

            // Add to in-memory map and persist to disk.
            users.put(username, u);
            saveLocked();
            return u;

        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Updates player statistics after a game ends.

     * Rules:
     * - If draw == true: both players draw++
     * - If draw == false: winner wins++, loser losses++

     * Important:
     * The server is responsible for calling this method with correct usernames.

     * @param winner winner username (or one player in a draw case)
     * @param loser loser username (or the other player in a draw case)
     * @param draw true for draw, false for win/loss
     * @throws IOException if saving fails
     */
    public void recordWinLossDraw(String winner, String loser, boolean draw) throws IOException {
        lock.writeLock().lock();
        try {
            // Look up both user records in the in-memory map.
            User uw = users.get(winner);
            User ul = users.get(loser);

            // Apply stats updates based on result type.
            if (draw) {
                if (uw != null) uw.draws++;
                if (ul != null) ul.draws++;
            } else {
                if (uw != null) uw.wins++;
                if (ul != null) ul.losses++;
            }

            // Persist stats updates.
            saveLocked();
        } finally {
            lock.writeLock().unlock();
        }
    }

    // -------------------------
    // Persistence
    // -------------------------

    /**
     * Loads users from disk into the in-memory map.

     * Steps:
     * - Clear existing in-memory entries.
     * - Ensure parent directory exists.
     * - Create the file if missing.
     * - Parse each non-empty line into a User object.

     * Any parsing issues are handled gracefully to avoid crashing the server.
     */
    private void load() {
        lock.writeLock().lock();
        try {
            // Start from a clean in-memory state.
            users.clear();

            // Ensure parent folder exists
            if (filePath.getParent() != null) {
                Files.createDirectories(filePath.getParent());
            }

            // If file doesn't exist, create it and return
            if (!Files.exists(filePath)) {
                Files.createFile(filePath);
                return;
            }

            // Read all lines from the storage file.
            for (String line : Files.readAllLines(filePath, StandardCharsets.UTF_8)) {
                if (line == null) continue;
                line = line.trim();
                if (line.isEmpty()) continue;

                // username|passwordHash|name|email|nickname|wins|losses|draws
                String[] p = line.split("\\|", -1);

                // We need indexes 0..7 => length must be at least 8
                if (p.length < 8) continue;

                // Construct a User object from fields.
                User u = new User(
                        p[0], // username
                        p[1], // passwordHash
                        p[2], // name
                        p[3], // email
                        p[4], // nickname
                        safeInt(p[5]),
                        safeInt(p[6]),
                        safeInt(p[7])
                );

                // Insert into in-memory map.
                users.put(u.username, u);
            }

        } catch (Exception e) {
            // Log and continue: failing to load should not crash the entire server.
            System.err.println("Failed to load users: " + e.getMessage());
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Writes the entire in-memory user map to disk.
     
     * Notes:
     * - Caller is expected to hold the write lock already.
     * - File is truncated and rewritten completely to reflect current state.
     *
     * @throws IOException if writing fails
     */
    private void saveLocked() throws IOException {
        // writeLock already held by caller in our usage
        try (BufferedWriter w = Files.newBufferedWriter(
                filePath,
                StandardCharsets.UTF_8,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.CREATE
        )) {
            // Serialize each user as one line in the agreed pipe-separated format.
            for (User u : users.values()) {
                w.write(String.join("|",
                        nullToEmpty(u.username),
                        nullToEmpty(u.passwordHash),
                        nullToEmpty(u.name),
                        nullToEmpty(u.email),
                        nullToEmpty(u.nickname),
                        String.valueOf(u.wins),
                        String.valueOf(u.losses),
                        String.valueOf(u.draws)
                ));
                w.newLine();
            }
        }
    }

    /**
     * Parses an integer safely.
     * If parsing fails, returns 0 as a fallback.
     */
    private static int safeInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception ignored) {
            return 0;
        }
    }

    /**
     * Normalizes null strings to empty strings to keep storage format consistent.
     */
    private static String nullToEmpty(String s) {
        return (s == null) ? "" : s;
    }
}
