/*
 * Student Registration Numbers:
 * CSY23106
 * CSY23094
 * CSY24117
 */

package netgame;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Represents one server-side Tic-Tac-Toe match between two users.
 * The server keeps the authoritative game state and validates every move.
 * Thread-safety: critical state is protected with synchronized methods and an AtomicBoolean flag.
 */
public class GameSession {

    /**
     * Possible end states of a match.
     * IN_PROGRESS: game continues.
     * WIN_X / WIN_O: corresponding symbol has 3-in-a-row.
     * DRAW: board full with no winner.
     * ABORTED: game ended early (e.g., disconnect or quit).
     */
    public enum Result { IN_PROGRESS, WIN_X, WIN_O, DRAW, ABORTED }

    // Username of the player assigned the 'X' symbol.
    private final String playerX;

    // Username of the player assigned the 'O' symbol.
    private final String playerO;

    // 3x3 board holding 'X', 'O', or ' ' (space) for empty cells.
    private final char[][] board = new char[3][3];

    // Username whose turn it currently is (must be either playerX or playerO).
    private String currentTurn;

    // Current match result; starts IN_PROGRESS and transitions to a terminal state when finished.
    private Result result = Result.IN_PROGRESS;

    // Separate finished flag used for quick thread-safe checks across threads.
    private final AtomicBoolean finished = new AtomicBoolean(false);

    /**
     * Creates a new match session.
     * Initializes the board to empty spaces and sets which user plays first.
     *
     * @param playerX    username assigned to symbol 'X'
     * @param playerO    username assigned to symbol 'O'
     * @param firstTurn  username who will play the first move
     */
    public GameSession(String playerX, String playerO, String firstTurn) {
        this.playerX = playerX;
        this.playerO = playerO;
        for (char[] r : board) Arrays.fill(r, ' ');
        this.currentTurn = firstTurn;
    }

    // Returns the username of player X.
    public String getPlayerX() { return playerX; }

    // Returns the username of player O.
    public String getPlayerO() { return playerO; }

    /**
     * Returns whose turn it is right now.
     * Synchronized because currentTurn is mutable shared state.
     */
    public synchronized String getCurrentTurn() { return currentTurn; }

    /**
     * Returns the current result state of the match.
     * Synchronized because result is mutable shared state.
     */
    public synchronized Result getResult() { return result; }

    /**
     * Returns true if the game is finished.
     * AtomicBoolean allows lock-free visibility across threads.
     */
    public boolean isFinished() { return finished.get(); }

    /**
     * Validates and applies a move for the given user.
     * Rules enforced:
     * - game must still be in progress
     * - it must be the player's turn
     * - row/col must be within 0..2
     * - target cell must be empty
     *
     * On success:
     * - writes 'X' or 'O' to the board
     * - recalculates game result
     * - advances the turn if game not finished
     *
     * @param username player making the move
     * @param row      board row (0..2)
     * @param col      board column (0..2)
     * @return         MoveOutcome containing either success data or an error message
     */
    public synchronized MoveOutcome playMove(String username, int row, int col) {
        if (finished.get() || result != Result.IN_PROGRESS) return MoveOutcome.error("Game already ended.");
        if (!username.equals(currentTurn)) return MoveOutcome.error("Not your turn.");
        if (row < 0 || row > 2 || col < 0 || col > 2) return MoveOutcome.error("Row/col out of bounds (0..2).");
        if (board[row][col] != ' ') return MoveOutcome.error("Cell already occupied.");

        // Determine which symbol the user plays based on whether they are playerX or playerO.
        char sym = username.equals(playerX) ? 'X' : 'O';

        // Apply the move to the board.
        board[row][col] = sym;

        // Evaluate if this move ended the game (win/draw) or continues.
        Result r = evaluate();
        if (r != Result.IN_PROGRESS) {
            result = r;
            finished.set(true);
        } else {
            // Toggle to the other player's turn when game continues.
            currentTurn = username.equals(playerX) ? playerO : playerX;
        }

        // Return a snapshot of state that the server can send to clients.
        return MoveOutcome.ok(sym, result, currentTurn, boardString());
    }

    /**
     * Aborts the game session (e.g., disconnect or quit).
     * Note: reason is currently not stored, but kept as a parameter for potential future logging.
     *
     * @param reason explanatory text for why the game was aborted
     */
    public synchronized void abort(String reason) {
        if (finished.get()) return;
        result = Result.ABORTED;
        finished.set(true);
    }

    /**
     * Encodes the board into a compact string format for network transport.
     * Format:
     * - 3 rows separated by '/'
     * - empty cells represented as '.'
     * Example: "X.O/..O/X.." ('.' means empty)
     *
     * @return serialized board state string
     */
    public synchronized String boardString() {
        // Encoded as "X.O/..O/X.." with '.' empty
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < 3; r++) {
            if (r > 0) sb.append('/');
            for (int c = 0; c < 3; c++) sb.append(board[r][c] == ' ' ? '.' : board[r][c]);
        }
        return sb.toString();
    }

    /**
     * Checks the board for:
     * - any winning row
     * - any winning column
     * - either winning diagonal
     * - draw condition when board is full
     *
     * @return the evaluated Result (IN_PROGRESS if no terminal condition met)
     */
    private Result evaluate() {
        // Check all rows and columns for a 3-in-a-row winner.
        for (int i = 0; i < 3; i++) {
            if (board[i][0] != ' ' && board[i][0] == board[i][1] && board[i][1] == board[i][2])
                return board[i][0] == 'X' ? Result.WIN_X : Result.WIN_O;
            if (board[0][i] != ' ' && board[0][i] == board[1][i] && board[1][i] == board[2][i])
                return board[0][i] == 'X' ? Result.WIN_X : Result.WIN_O;
        }

        // Check main diagonal.
        if (board[0][0] != ' ' && board[0][0] == board[1][1] && board[1][1] == board[2][2])
            return board[0][0] == 'X' ? Result.WIN_X : Result.WIN_O;

        // Check anti-diagonal.
        if (board[0][2] != ' ' && board[0][2] == board[1][1] && board[1][1] == board[2][0])
            return board[0][2] == 'X' ? Result.WIN_X : Result.WIN_O;

        // If any cell is empty, the game is still in progress.
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 3; c++)
                if (board[r][c] == ' ') return Result.IN_PROGRESS;

        // No empty cells and no winner means draw.
        return Result.DRAW;
    }

    /**
     * Value object returned by playMove().
     * Contains either:
     * - ok=true with symbol/result/nextTurn/board data, or
     * - ok=false with an error message explaining why the move was rejected.
     */
    public static class MoveOutcome {
        // True if the move was accepted and applied.
        public final boolean ok;

        // Error message if ok=false; null when ok=true.
        public final String error;

        // Symbol placed for this move ('X' or 'O') when ok=true.
        public final char symbol;

        // Result after applying the move (may still be IN_PROGRESS).
        public final Result result;

        // Username who should play next when ok=true and game continues.
        public final String nextTurn;

        // Serialized board state after the move when ok=true.
        public final String board;

        /**
         * Internal constructor used by the factory methods below.
         * Keeps object creation consistent and prevents partial/invalid instances.
         */
        private MoveOutcome(boolean ok, String error, char symbol, Result result, String nextTurn, String board) {
            this.ok = ok;
            this.error = error;
            this.symbol = symbol;
            this.result = result;
            this.nextTurn = nextTurn;
            this.board = board;
        }

        /**
         * Factory method for a successful move outcome.
         * @param symbol   symbol placed ('X'/'O')
         * @param result   updated game result
         * @param nextTurn next player's username
         * @param board    serialized board snapshot
         * @return         MoveOutcome representing success
         */
        public static MoveOutcome ok(char symbol, Result result, String nextTurn, String board) {
            return new MoveOutcome(true, null, symbol, result, nextTurn, board);
        }

        /**
         * Factory method for a rejected/failed move outcome.
         * @param error human-readable reason why the move was rejected
         * @return      MoveOutcome representing failure
         */
        public static MoveOutcome error(String error) {
            return new MoveOutcome(false, error, '\0', Result.IN_PROGRESS, null, null);
        }
    }
}
