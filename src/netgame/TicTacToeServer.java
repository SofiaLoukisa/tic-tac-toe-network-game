/*
 * Student Registration Numbers:
 * CSY23106
 * CSY23094
 * CSY24117
 */

package netgame;

import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.*;

/**
 * Multi-client TCP server for Tic-Tac-Toe.

 * Responsibilities:
 * - Accept incoming TCP connections.
 * - Maintain a registry of online users (username -> ClientHandler).
 * - Manage challenge requests between users.
 * - Create and manage active game sessions.
 * - Validate and broadcast moves.
 * - Persist and update user statistics via UserStore.

 * Concurrency notes:
 * - Each connected client runs on its own handler thread.
 * - Shared state is held in concurrent maps for thread-safe access.
 */
public class TicTacToeServer {

    // Default TCP port used by the server.
    public static final int DEFAULT_PORT = 12345;

    // Server listening port (can be overridden via command-line argument).
    private final int port;

    // Persistent storage for registered users and game statistics.
    private final UserStore userStore;

    // Online user sessions: username -> client handler.
    private final ConcurrentHashMap<String, ClientHandler> online = new ConcurrentHashMap<>();

    // Pending challenges stored as a unique key "from->to".
    private final ConcurrentHashMap<String, String> pendingChallenges = new ConcurrentHashMap<>();

    // Active games mapped by username: username -> game session.
    // Both players in the same match point to the same GameSession instance.
    private final ConcurrentHashMap<String, GameSession> gamesByUser = new ConcurrentHashMap<>();

    // Thread pool used to execute client handlers.
    private final ExecutorService pool = Executors.newCachedThreadPool();

    /**
     * Creates a new server instance bound to the given port.
     * Also initializes the user store at "data/users.json".

     * @param port server TCP port
     */
    public TicTacToeServer(int port) {
        this.port = port;
        this.userStore = new UserStore(Path.of("data", "users.json"));
    }

    /**
     * Exposes the user store so client handlers can authenticate/register users.
     */
    public UserStore userStore() { return userStore; }

    /**
     * Checks if a specific username is currently online.
     */
    public boolean isUserOnline(String username) { return online.containsKey(username); }

    /**
     * Checks if a specific username is currently in an active game.
     */
    public boolean isInGame(String username) { return gamesByUser.containsKey(username); }

    /**
     * Marks a user as online by registering their handler.
     * Broadcasts an informational message to all online users.
     */
    public void markOnline(String username, ClientHandler handler) {
        online.put(username, handler);
        broadcastInfo(username + " is now online.");
    }

    /**
     * Marks a user as offline by removing them from the online registry.
     * Broadcasts an informational message to all remaining online users.
     */
    public void markOffline(String username) {
        online.remove(username);
        broadcastInfo(username + " went offline.");
    }

    /**
     * Returns a sorted set of currently online usernames.
     * A TreeSet is used to provide stable ordering for display.
     */
    public Set<String> getOnlineUsers() {
        return new TreeSet<>(online.keySet());
    }

    /**
     * Broadcasts an INFO message to all currently online clients.
     */
    private void broadcastInfo(String msg) {
        for (ClientHandler h : online.values()) h.sendLine(Protocol.INFO + "|" + msg);
    }

    /**
     * Builds the internal unique key used for identifying a challenge.
     * Format: from->to
     */
    private static String key(String from, String to) { return from + "->" + to; }

    /**
     * Sends a challenge request from one user to another.

     * Validation performed:
     * - challenger must be online
     * - target must be online
     * - cannot challenge yourself
     * - neither user can already be in a game
     * - duplicate pending challenge is rejected

     * On success:
     * - challenger receives CHALLENGE_SENT
     * - target receives CHALLENGE_FROM
     */
    public void sendChallenge(String from, String to) {
        ClientHandler fromH = online.get(from);
        ClientHandler toH = online.get(to);

        if (fromH == null) return;
        if (toH == null) { fromH.sendError("TARGET_OFFLINE", "User not online: " + to); return; }
        if (from.equalsIgnoreCase(to)) { fromH.sendError("BAD_INPUT", "Cannot challenge yourself."); return; }
        if (isInGame(from) || isInGame(to)) { fromH.sendError("BUSY", "Either you or target is already in a game."); return; }

        String k = key(from, to);
        if (pendingChallenges.putIfAbsent(k, "PENDING") != null) { fromH.sendError("DUPLICATE", "Challenge already pending."); return; }

        fromH.sendLine(Protocol.CHALLENGE_SENT + "|" + to);
        toH.sendLine(Protocol.CHALLENGE_FROM + "|" + from);
    }

    /**
     * Accepts an existing pending challenge and starts a new game session.

     * Expected usage:
     * - "from" is the challenger
     * - "to" is the acceptor

     * Validation performed:
     * - pending challenge must exist
     * - both users must still be online
     * - neither user can already be in a game

     * On success:
     * - creates a GameSession and registers it for both players
     * - sends GAME_START to both clients
     * - notifies which user plays first
     */
    public void acceptChallenge(String from, String to) throws Exception {
        ClientHandler fromH = online.get(from);
        ClientHandler toH = online.get(to);

        String k = key(from, to);
        if (pendingChallenges.remove(k) == null) { if (toH != null) toH.sendError("NO_CHALLENGE", "No pending challenge from " + from); return; }

        if (fromH == null || toH == null) { if (toH != null) toH.sendError("OFFLINE", "Challenger is offline."); return; }
        if (isInGame(from) || isInGame(to)) { toH.sendError("BUSY", "Either you or challenger is already in a game."); return; }

        // challenger = X, acceptor = O
        String firstTurn = Math.random() < 0.5 ? from : to;

        GameSession game = new GameSession(from, to, firstTurn);
        gamesByUser.put(from, game);
        gamesByUser.put(to, game);

        fromH.sendLine(Protocol.GAME_START + "|X|" + to + "|" + firstTurn);
        toH.sendLine(Protocol.GAME_START + "|O|" + from + "|" + firstTurn);

        notifyTurn(game);
    }

    /**
     * Rejects a pending challenge.

     * On success:
     * - challenger receives CHALLENGE_REJECTED
     * - rejector receives an OK confirmation message
     */
    public void rejectChallenge(String from, String to) {
        ClientHandler fromH = online.get(from);
        ClientHandler toH = online.get(to);

        String k = key(from, to);
        if (pendingChallenges.remove(k) == null) { if (toH != null) toH.sendError("NO_CHALLENGE", "No pending challenge from " + from); return; }

        if (fromH != null) fromH.sendLine(Protocol.CHALLENGE_REJECTED + "|" + to);
        if (toH != null) toH.sendOk("Rejected challenge from " + from);
    }

    /**
     * Processes a move request from a user.

     * Steps:
     * - Validate user is online and in a game session
     * - Ask GameSession to validate and apply move
     * - Broadcast MOVE_UPDATE to both players
     * - If game ended, finalize and update statistics
     * - Otherwise notify whose turn it is next
     */
    public void processMove(String user, int row, int col) throws Exception {
        ClientHandler h = online.get(user);
        GameSession game = gamesByUser.get(user);
        if (h == null || game == null) { if (h != null) h.sendError("NOT_IN_GAME", "Not in a game."); return; }

        GameSession.MoveOutcome out = game.playMove(user, row, col);
        if (!out.ok) { h.sendError("INVALID_MOVE", out.error); return; }

        ClientHandler hx = online.get(game.getPlayerX());
        ClientHandler ho = online.get(game.getPlayerO());

        if (hx != null) hx.sendLine(Protocol.MOVE_UPDATE + "|" + row + "|" + col + "|" + out.symbol + "|" + out.nextTurn + "|" + out.board);
        if (ho != null) ho.sendLine(Protocol.MOVE_UPDATE + "|" + row + "|" + col + "|" + out.symbol + "|" + out.nextTurn + "|" + out.board);

        if (out.result != GameSession.Result.IN_PROGRESS) finalizeGame(game, out.result);
        else notifyTurn(game);
    }

    /**
     * Sends turn-related INFO messages to both players:
     * - current turn player: "Your turn..."
     * - other player: "Waiting for opponent..."
     */
    private void notifyTurn(GameSession game) {
        String turn = game.getCurrentTurn();
        ClientHandler th = online.get(turn);
        ClientHandler oh = online.get(other(turn, game));
        if (th != null) th.sendInfo("Your turn. Use move <row> <col> (0..2).");
        if (oh != null) oh.sendInfo("Waiting for opponent...");
    }

    /**
     * Returns the opponent username for a given user in the specified game.
     */
    private static String other(String u, GameSession game) {
        return u.equals(game.getPlayerX()) ? game.getPlayerO() : game.getPlayerX();
    }

    /**
     * Finalizes a game after it ends.

     * Responsibilities:
     * - Determine outcome string and winner (if any)
     * - Update persistent statistics through UserStore
     * - Send GAME_OVER to both players
     * - Refresh stats in each handler session object
     * - Remove the game from the active games map
     */
    private void finalizeGame(GameSession game, GameSession.Result r) throws Exception {
        String x = game.getPlayerX();
        String o = game.getPlayerO();

        String outcome;
        String winner = "";

        if (r == GameSession.Result.WIN_X) { outcome = "WIN"; winner = x; userStore.recordWinLossDraw(x, o, false); }
        else if (r == GameSession.Result.WIN_O) { outcome = "WIN"; winner = o; userStore.recordWinLossDraw(o, x, false); }
        else if (r == GameSession.Result.DRAW) { outcome = "DRAW"; userStore.recordWinLossDraw(x, o, true); }
        else { outcome = "ABORTED"; }

        String board = game.boardString();

        ClientHandler hx = online.get(x);
        ClientHandler ho = online.get(o);

        if (hx != null) { refreshStats(hx); hx.sendLine(Protocol.GAME_OVER + "|" + outcome + "|" + winner + "|" + board); hx.sendStats(); }
        if (ho != null) { refreshStats(ho); ho.sendLine(Protocol.GAME_OVER + "|" + outcome + "|" + winner + "|" + board); ho.sendStats(); }

        gamesByUser.remove(x);
        gamesByUser.remove(o);
    }

    /**
     * Synchronizes the in-memory stats inside the ClientHandler's authenticated user
     * with the latest persisted values from UserStore.

     * This keeps the current session object aligned with stored data.
     */
    private void refreshStats(ClientHandler h) {
        User s = h.getUserOrNull();
        if (s == null) return;
        User u = userStore.getUser(s.username);
        if (u == null) return;
        s.wins = u.wins; s.losses = u.losses; s.draws = u.draws;
    }

    /**
     * Allows a user to quit an active game.

     * Behavior:
     * - If user is not in a game, returns an error.
     * - Otherwise aborts the game and informs both players.
     * - Removes game mapping for both users.
     */
    public void quitGame(String user) {
        GameSession game = gamesByUser.get(user);
        if (game == null) {
            ClientHandler h = online.get(user);
            if (h != null) h.sendError("NOT_IN_GAME", "Not in a game.");
            return;
        }
        String other = other(user, game);

        ClientHandler uH = online.get(user);
        ClientHandler oH = online.get(other);

        game.abort(user + " quit.");
        if (uH != null) uH.sendInfo("You left the game. Game aborted.");
        if (oH != null) oH.sendInfo("Opponent left the game. Game aborted.");

        gamesByUser.remove(user);
        gamesByUser.remove(other);
    }

    /**
     * Handles the case where a user disconnects while in a game.
     * Aborts the match and notifies the remaining opponent.
     */
    public void handleDisconnectInGame(String user) {
        GameSession game = gamesByUser.get(user);
        if (game == null) return;

        String other = other(user, game);
        ClientHandler oH = online.get(other);
        game.abort("Opponent disconnected: " + user);
        if (oH != null) oH.sendInfo("Opponent disconnected. Game aborted.");

        gamesByUser.remove(user);
        gamesByUser.remove(other);
    }

    /**
     * Starts the server accept loop.

     * - Opens a ServerSocket bound to the configured port.
     * - Accepts incoming sockets forever.
     * - For each connection, creates a new ClientHandler and executes it on the thread pool.
     */
    public void start() throws Exception {
        System.out.println("TicTacToeServer listening on port " + port);
        try (ServerSocket ss = new ServerSocket(port)) {
            while (true) {
                Socket s = ss.accept();
                pool.submit(new ClientHandler(s, this));
            }
        } finally {
            // Best-effort shutdown of handler threads if server loop exits.
            pool.shutdownNow();
        }
    }

    /**
     * Server entry point.
     * Optional args: port
     */
    public static void main(String[] args) throws Exception {
        int port = DEFAULT_PORT;
        if (args.length >= 1) port = Integer.parseInt(args[0]);
        new TicTacToeServer(port).start();
    }
}
