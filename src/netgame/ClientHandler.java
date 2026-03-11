/*
 * Student Registration Numbers:
 * CSY23106
 * CSY23094
 * CSY24117
 */


package netgame;

import java.io.*;
import java.net.Socket;
import java.util.Locale;
import java.util.Set;

/**
 * One handler thread per connected TCP client.

 * Responsibilities:
 * - Maintain a single client session over a TCP socket.
 * - Read line-based protocol commands from the client.
 * - Validate/parse commands and delegate operations to the server.
 * - Send protocol responses back to the client.

 * Robustness rule:
 * - A malformed command must NOT crash the handler thread.
 * - All parsing/handling exceptions are caught and translated to an ERROR response.
 */
public class ClientHandler implements Runnable {

    /** The TCP socket connected to this client. */
    private final Socket socket;

    /** Reference to the main server object (shared state / operations). */
    private final TicTacToeServer server;

    /** Input stream wrapper for reading line-based commands from the client. */
    private BufferedReader in;

    /** Output stream wrapper for sending line-based responses to the client. */
    private PrintWriter out;

    /** Controls the main read loop; set to false on shutdown/disconnect. */
    private volatile boolean running = true;

    // Session state

    /** The authenticated user for this connection (null if not logged in). */
    private User authenticatedUser = null;

    /**
     * Creates a handler bound to a specific client socket.

     * @param socket the accepted client socket
     * @param server reference to the server (used to call shared operations)
     */
    public ClientHandler(Socket socket, TicTacToeServer server) {
        this.socket = socket;
        this.server = server;
    }

    /**
     * Sends a raw protocol line to the client.

     * Synchronized to prevent concurrent writes if server threads
     * or game events send messages at the same time.

     * @param line a single protocol message line
     */
    public synchronized void sendLine(String line) {
        out.println(line);
        out.flush();
    }

    /** Convenience method: send an OK response. */
    public void sendOk(String msg) { sendLine(Protocol.OK + "|" + msg); }

    /** Convenience method: send an INFO message. */
    public void sendInfo(String msg) { sendLine(Protocol.INFO + "|" + msg); }

    /** Convenience method: send an ERROR response with a code and message. */
    public void sendError(String code, String msg) { sendLine(Protocol.ERROR + "|" + code + "|" + msg); }

    /**
     * Sends the current user's statistics (wins/losses/draws) to the client.
     * If the user is not logged in, this does nothing.
     */
    public void sendStats() {
        if (authenticatedUser == null) return;
        sendLine(Protocol.STATS + "|" + authenticatedUser.wins + "|" + authenticatedUser.losses + "|" + authenticatedUser.draws);
    }

    /** @return the authenticated user for this session, or null if not logged in. */
    public User getUserOrNull() { return authenticatedUser; }

    /** @return the username for this session, or null if not logged in. */
    public String getUsernameOrNull() { return authenticatedUser == null ? null : authenticatedUser.username; }

    /**
     * Main handler thread entry point.

     * - Initializes socket IO streams.
     * - Sends greeting/usage info.
     * - Continuously reads protocol lines until disconnect or stop flag.
     * - Delegates each non-empty line to handleLine().

     * Any exception in parsing/handling is converted into a safe ERROR response.
     */
    @Override
    public void run() {
        try {
            // Create stream wrappers for line-based protocol
            in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream()), true);

            // Initial greeting to guide the user
            sendInfo("Connected. Use REGISTER or LOGIN.");

            String line;
            while (running && (line = in.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;

                // Catch ANY exception from parsing/handling to keep server stable.
                try {
                    handleLine(line);
                } catch (Exception e) {
                    // Return a generic BAD_REQUEST with the exception message if available
                    sendError("BAD_REQUEST", e.getMessage() == null ? "Invalid request." : e.getMessage());
                }
            }
        } catch (IOException ignored) {
            // Client disconnected (normal or abnormal). We handle cleanup in finally.
        } finally {
            // Always cleanup server state and socket resources
            cleanupOnDisconnect();
        }
    }

    /**
     * Parses and dispatches a single protocol line.

     * Expected format:
     *  TYPE|field1|field2|...

     * The command token is normalized to uppercase to make the protocol case-insensitive.

     * @param line a non-empty line received from the client
     * @throws Exception to be caught by the caller and converted to an ERROR response
     */
    private void handleLine(String line) throws Exception {
        String[] parts = line.split("\\|", -1);
        String type = parts[0].trim().toUpperCase(Locale.ROOT);

        // Dispatch to specific command handlers
        switch (type) {
            case Protocol.REGISTER -> onRegister(parts);
            case Protocol.LOGIN -> onLogin(parts);
            case Protocol.LOGOUT -> onLogout();
            case Protocol.LIST -> onList();
            case Protocol.CHALLENGE -> onChallenge(parts);
            case Protocol.CHALLENGE_ACCEPT -> onChallengeAccept(parts);
            case Protocol.CHALLENGE_REJECT -> onChallengeReject(parts);
            case Protocol.MOVE -> onMove(parts);
            case Protocol.QUIT_GAME -> onQuitGame();
            default -> sendError("UNKNOWN_CMD", "Unknown command: " + type);
        }
    }

    /**
     * Enforces authentication for commands that require a logged-in session.

     * Throws an exception so the caller can convert it to a BAD_REQUEST/ERROR response.
     */
    private void requireLoggedIn() {
        if (authenticatedUser == null) throw new IllegalStateException("Not logged in.");
    }

    /**
     * REGISTER command handler.

     * Format:
     *  REGISTER|username|password|name|email|[nickname]

     * Performs basic input validation and delegates user creation to UserStore.
     */
    private void onRegister(String[] p) throws Exception {
        // REGISTER|username|password|name|email|[nickname]
        if (p.length < 5) {
            sendError("BAD_FORMAT", "REGISTER|username|password|name|email|[nickname]");
            return;
        }

        String username = p[1].trim();
        String password = p[2];
        String name = p[3].trim();
        String email = p[4].trim();
        String nickname = p.length >= 6 ? p[5].trim() : "";

        // Validate required fields
        if (username.isBlank() || password.isBlank()) {
            sendError("BAD_INPUT", "Empty username/password.");
            return;
        }

        // Basic username policy to prevent weird inputs
        if (!username.matches("[A-Za-z0-9_]{3,20}")) {
            sendError("BAD_INPUT", "Username 3-20 chars (letters/digits/_).");
            return;
        }

        try {
            // Delegate registration to the persistent user store
            User u = server.userStore().register(username, password, name, email, nickname);
            if (u == null) {
                sendError("USERNAME_TAKEN", "Username already exists.");
                return;
            }
            sendOk("Registered. Now LOGIN.");
        } catch (IOException e) {
            // If persistence fails, report a safe error message
            sendError("IO_ERROR", "Could not save user data.");
        }
    }

    /**
     * LOGIN command handler.

     * Format:
     *  LOGIN|username|password

     * On success:
     *  - Stores authenticatedUser in session state
     *  - Marks user as online in the server
     *  - Sends OK + STATS back to the client
     */
    private void onLogin(String[] p) {
        // LOGIN|username|password
        if (p.length < 3) {
            sendError("BAD_FORMAT", "LOGIN|username|password");
            return;
        }
        if (authenticatedUser != null) {
            sendError("ALREADY_LOGGED_IN", "Already logged in.");
            return;
        }

        // Authenticate via UserStore
        User u = server.userStore().authenticate(p[1].trim(), p[2]);
        if (u == null) {
            sendError("AUTH_FAILED", "Invalid credentials.");
            return;
        }

        // Prevent duplicate online sessions for the same account
        if (server.isUserOnline(u.username)) {
            sendError("ALREADY_ONLINE", "User already online.");
            return;
        }

        // Session becomes authenticated
        authenticatedUser = u;

        // Register handler under this username on the server
        server.markOnline(u.username, this);

        // Inform client
        sendOk("Logged in as " + u.username);

        // Send stats immediately after login
        sendStats();
    }

    /**
     * LOGOUT command handler.

     * - Requires being logged in.
     * - Refuses logout if the user is currently in a game.
     * - On success, removes user from online registry and clears session state.
     */
    private void onLogout() {
        if (authenticatedUser == null) {
            sendError("NOT_LOGGED_IN", "Not logged in.");
            return;
        }

        String u = authenticatedUser.username;
        if (server.isInGame(u)) {
            sendError("IN_GAME", "Quit game first (QUIT_GAME).");
            return;
        }

        // Remove from server online map and clear session state
        server.markOffline(u);
        authenticatedUser = null;
        sendOk("Logged out.");
    }

    /**
     * LIST command handler.

     * Sends a comma-separated list of other online users (excluding self).
     */
    private void onList() {
        requireLoggedIn();

        // Copy server online set so we can safely manipulate it for output
        Set<String> online = server.getOnlineUsers();

        // Exclude self from display
        online.remove(authenticatedUser.username);

        // Reply to this client only
        sendLine(Protocol.ONLINE + "|" + String.join(",", online));
    }

    /**
     * CHALLENGE command handler.

     * Format:
     *  CHALLENGE|targetUsername

     * Delegates challenge delivery to the server.
     */
    private void onChallenge(String[] p) {
        requireLoggedIn();
        if (p.length < 2) {
            sendError("BAD_FORMAT", "CHALLENGE|targetUsername");
            return;
        }
        server.sendChallenge(authenticatedUser.username, p[1].trim());
    }

    /**
     * CHALLENGE_ACCEPT command handler.

     * Format:
     *  CHALLENGE_ACCEPT|fromUsername

     * Delegates acceptance to the server, which will start the game session.
     */
    private void onChallengeAccept(String[] p) {
        requireLoggedIn();
        if (p.length < 2) {
            sendError("BAD_FORMAT", "CHALLENGE_ACCEPT|fromUsername");
            return;
        }
        try {
            server.acceptChallenge(p[1].trim(), authenticatedUser.username);
        } catch (Exception e) {
            // Surface server-side logic errors safely
            sendError("SERVER_ERROR", e.getMessage());
        }
    }

    /**
     * CHALLENGE_REJECT command handler.

     * Format:
     *  CHALLENGE_REJECT|fromUsername

     * Delegates rejection to the server.
     */
    private void onChallengeReject(String[] p) {
        requireLoggedIn();
        if (p.length < 2) {
            sendError("BAD_FORMAT", "CHALLENGE_REJECT|fromUsername");
            return;
        }
        server.rejectChallenge(p[1].trim(), authenticatedUser.username);
    }

    /**
     * MOVE command handler.

     * Format:
     *  MOVE|row|col

     * Validates row/col are integers and delegates move processing to the server/game session.
     */
    private void onMove(String[] p) {
        requireLoggedIn();
        if (p.length < 3) {
            sendError("BAD_FORMAT", "MOVE|row|col");
            return;
        }
        int row, col;
        try {
            row = Integer.parseInt(p[1].trim());
            col = Integer.parseInt(p[2].trim());
        } catch (NumberFormatException e) {
            sendError("BAD_INPUT", "Row/col must be integers (0..2).");
            return;
        }

        try {
            server.processMove(authenticatedUser.username, row, col);
        } catch (Exception e) {
            // Return server/game validation errors
            sendError("SERVER_ERROR", e.getMessage());
        }
    }

    /**
     * QUIT_GAME command handler.

     * Delegates quitting/aborting the current game to the server.
     */
    private void onQuitGame() {
        requireLoggedIn();
        server.quitGame(authenticatedUser.username);
    }

    /**
     * Cleanup logic executed when:
     *  - client disconnects
     *  - socket errors occur
     *  - handler loop exits

     * Ensures:
     *  - user is marked offline
     *  - ongoing games are handled gracefully
     *  - socket is closed
     */
    private void cleanupOnDisconnect() {
        running = false;

        try {
            if (authenticatedUser != null) {
                String u = authenticatedUser.username;

                // Remove user from online registry
                server.markOffline(u);

                // If they were in a game, abort gracefully and notify opponent
                server.handleDisconnectInGame(u);
            }
        } finally {
            // Always close the socket resource
            try { socket.close(); } catch (IOException ignored) {}
        }
    }
}
