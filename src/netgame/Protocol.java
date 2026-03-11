/*
 * Student Registration Numbers:
 * CSY23106
 * CSY23094
 * CSY24117
 */

package netgame;

/**
 * Defines all protocol message types used for communication
 * between clients and the server.

 * The protocol is line-based and text-oriented.
 * Each message follows the format:

 * TYPE|field1|field2|...

 * This class acts as a central registry of all valid message
 * identifiers to avoid hard-coded strings throughout the codebase.
 */
public final class Protocol {

    /**
     * Private constructor to prevent instantiation.
     * This class is intended to be used only as a static constants holder.
     */
    private Protocol() {}

    // ================= Client -> Server messages =================

    // Request to register a new user account.
    public static final String REGISTER = "REGISTER";

    // Request to authenticate an existing user.
    public static final String LOGIN = "LOGIN";

    // Request to log out the currently authenticated user.
    public static final String LOGOUT = "LOGOUT";

    // Request the list of currently online users.
    public static final String LIST = "LIST";

    // Send a game challenge to another user.
    public static final String CHALLENGE = "CHALLENGE";

    // Accept a previously received challenge.
    public static final String CHALLENGE_ACCEPT = "CHALLENGE_ACCEPT";

    // Reject a previously received challenge.
    public static final String CHALLENGE_REJECT = "CHALLENGE_REJECT";

    // Submit a move during an active game.
    public static final String MOVE = "MOVE";

    // Quit the current active game.
    public static final String QUIT_GAME = "QUIT_GAME";

    // ================= Server -> Client messages =================

    // Indicates successful completion of a request.
    public static final String OK = "OK";

    // Indicates an error occurred while processing a request.
    public static final String ERROR = "ERROR";

    // Contains a list of online users.
    public static final String ONLINE = "ONLINE";

    // Notifies a user that they have received a challenge.
    public static final String CHALLENGE_FROM = "CHALLENGE_FROM";

    // Confirms that a challenge has been sent successfully.
    public static final String CHALLENGE_SENT = "CHALLENGE_SENT";

    // Notifies that a challenge was rejected.
    public static final String CHALLENGE_REJECTED = "CHALLENGE_REJECTED";

    // Signals the start of a new game session.
    public static final String GAME_START = "GAME_START";

    // Sends an update after a move has been played.
    public static final String MOVE_UPDATE = "MOVE_UPDATE";

    // Signals that the game has ended.
    public static final String GAME_OVER = "GAME_OVER";

    // Sends informational messages to the client.
    public static final String INFO = "INFO";

    // Sends the user's current statistics (wins, losses, draws).
    public static final String STATS = "STATS";
}
