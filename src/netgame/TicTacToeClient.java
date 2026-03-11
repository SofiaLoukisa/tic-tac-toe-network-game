/*
 * Student Registration Numbers:
 * CSY23106
 * CSY23094
 * CSY24117
 */

package netgame;

import java.io.*;
import java.net.Socket;

/**
 * Command-line interface (CLI) client for the TicTacToe server.

 * The client connects to the server via TCP and allows the user
 * to send text-based commands.

 * A dedicated background thread listens for server messages
 * while the main thread handles user input.
 */
public class TicTacToeClient {

    // Default server host (localhost)
    public static final String DEFAULT_HOST = "127.0.0.1";

    // Default server port
    public static final int DEFAULT_PORT = 12345;

    // Target server connection details
    private final String host;
    private final int port;

    // Input stream from server
    private BufferedReader in;

    // Output stream to server
    private PrintWriter out;

    /**
     * Creates a new client instance for the given host and port.
     */
    public TicTacToeClient(String host, int port) {
        this.host = host;
        this.port = port;
    }

    /**
     * Starts the client.

     * Establishes a socket connection to the server,
     * initializes input/output streams,
     * starts the background reader thread,
     * and processes user commands from standard input.
     */
    public void start() throws Exception {
        try (Socket socket = new Socket(host, port)) {

            // Initialize communication streams
            in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream()), true);

            System.out.println("Connected to " + host + ":" + port);
            printHelp();

            // Start background thread for server messages
            Thread reader = new Thread(this::readLoop, "server-reader");
            reader.setDaemon(true);
            reader.start();

            // Read user commands from console
            try (BufferedReader console = new BufferedReader(new InputStreamReader(System.in))) {
                while (true) {
                    System.out.print("> ");
                    String cmd = console.readLine();
                    if (cmd == null) break;

                    cmd = cmd.trim();
                    if (cmd.isEmpty()) continue;

                    // Exit command
                    if (cmd.equalsIgnoreCase("exit")) {
                        send(Protocol.LOGOUT);
                        break;
                    }

                    // Help command
                    if (cmd.equalsIgnoreCase("help")) {
                        printHelp();
                        continue;
                    }

                    // Handle all other commands
                    handleCommand(cmd);
                }
            }
        }
    }

    /**
     * Background loop that continuously reads messages from the server.
     */
    private void readLoop() {
        try {
            String line;
            while ((line = in.readLine()) != null) {
                handleServerLine(line);
            }
        } catch (IOException e) {
            System.out.println("[Disconnected]");
        }
    }

    /**
     * Parses and processes a single line received from the server.
     */
    private void handleServerLine(String line) {
        String[] p = line.split("\\|", -1);
        String type = p[0];

        switch (type) {

            // Successful operation response
            case Protocol.OK ->
                    System.out.println("[OK] " + get(p, 1));

            // Error response
            case Protocol.ERROR ->
                    System.out.println("[ERROR " + get(p, 1) + "] " + get(p, 2));

            // Informational message
            case Protocol.INFO ->
                    System.out.println("[INFO] " + get(p, 1));

            // User statistics
            case Protocol.STATS ->
                    System.out.println("[STATS] wins=" + get(p, 1)
                            + " losses=" + get(p, 2)
                            + " draws=" + get(p, 3));

            // Online users list
            case Protocol.ONLINE ->
                    System.out.println("[ONLINE] "
                            + (get(p, 1).isBlank() ? "(none)" : get(p, 1)));

            // Incoming challenge
            case Protocol.CHALLENGE_FROM ->
                    System.out.println("[CHALLENGE] From " + get(p, 1)
                            + " (accept <u> / reject <u>)");

            // Challenge sent confirmation
            case Protocol.CHALLENGE_SENT ->
                    System.out.println("[CHALLENGE] Sent to " + get(p, 1));

            // Challenge rejection notice
            case Protocol.CHALLENGE_REJECTED ->
                    System.out.println("[CHALLENGE] Rejected by " + get(p, 1));

            // Game start notification
            case Protocol.GAME_START -> {
                String sym = get(p, 1);
                String opp = get(p, 2);
                String first = get(p, 3);
                System.out.println("[GAME] Start vs " + opp
                        + " | you=" + sym + " | first=" + first);
                System.out.println("[GAME] Use: move <row> <col> (0..2)");
            }

            // Move update from server
            case Protocol.MOVE_UPDATE -> {
                int row = parseInt(get(p, 1));
                int col = parseInt(get(p, 2));
                String sym = get(p, 3);
                String next = get(p, 4);
                String board = get(p, 5);
                System.out.println("[MOVE] (" + row + "," + col + ")="
                        + sym + " next=" + next);
                printBoard(board);
            }

            // Game over notification
            case Protocol.GAME_OVER -> {
                String outcome = get(p, 1);
                String winner = get(p, 2);
                String board = get(p, 3);
                printBoard(board);

                if ("DRAW".equalsIgnoreCase(outcome))
                    System.out.println("[GAME OVER] Draw.");
                else if ("WIN".equalsIgnoreCase(outcome))
                    System.out.println("[GAME OVER] Winner: " + winner);
                else
                    System.out.println("[GAME OVER] " + outcome);

                System.out.println("[INFO] To play again, use challenge <user>.");
            }

            // Fallback for unrecognized messages
            default ->
                    System.out.println("[SERVER] " + line);
        }
    }

    /**
     * Parses and sends a user command to the server.
     */
    private void handleCommand(String cmd) {
        String[] t = cmd.split("\\s+");
        String c = t[0].toLowerCase();

        switch (c) {

            // User registration command
            case "register" -> {
                if (t.length < 5) {
                    System.out.println("Usage: register <username> <password> <name> <email> [nickname]");
                    return;
                }
                String nick = t.length >= 6 ? t[5] : "";
                send(Protocol.REGISTER + "|" + t[1] + "|" + t[2] + "|" + t[3] + "|" + t[4] + "|" + nick);
            }

            // Login command
            case "login" -> {
                if (t.length < 3) {
                    System.out.println("Usage: login <username> <password>");
                    return;
                }
                send(Protocol.LOGIN + "|" + t[1] + "|" + t[2]);
            }

            // Logout command
            case "logout" -> send(Protocol.LOGOUT);

            // List online users
            case "list" -> send(Protocol.LIST);

            // Send challenge
            case "challenge" -> {
                if (t.length < 2) {
                    System.out.println("Usage: challenge <username>");
                    return;
                }
                send(Protocol.CHALLENGE + "|" + t[1]);
            }

            // Accept challenge
            case "accept" -> {
                if (t.length < 2) {
                    System.out.println("Usage: accept <username>");
                    return;
                }
                send(Protocol.CHALLENGE_ACCEPT + "|" + t[1]);
            }

            // Reject challenge
            case "reject" -> {
                if (t.length < 2) {
                    System.out.println("Usage: reject <username>");
                    return;
                }
                send(Protocol.CHALLENGE_REJECT + "|" + t[1]);
            }

            // Play move
            case "move" -> {
                if (t.length < 3) {
                    System.out.println("Usage: move <row> <col>");
                    return;
                }
                send(Protocol.MOVE + "|" + t[1] + "|" + t[2]);
            }

            // Quit current game
            case "quitgame" -> send(Protocol.QUIT_GAME);

            // Unknown command
            default -> System.out.println("Unknown command. Type help.");
        }
    }

    /**
     * Sends a raw protocol line to the server.
     */
    private void send(String line) {
        out.println(line);
        out.flush();
    }

    /**
     * Safe array access helper.
     */
    private static String get(String[] a, int i) {
        return i >= 0 && i < a.length ? a[i] : "";
    }

    /**
     * Safe integer parsing helper.
     */
    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * Prints all supported client commands.
     */
    private static void printHelp() {
        System.out.println("Commands:");
        System.out.println("  register <username> <password> <name> <email> [nickname]");
        System.out.println("  login <username> <password>");
        System.out.println("  list");
        System.out.println("  challenge <username>");
        System.out.println("  accept <username> | reject <username>");
        System.out.println("  move <row> <col>  (0..2)");
        System.out.println("  quitgame");
        System.out.println("  logout");
        System.out.println("  help");
        System.out.println("  exit");
    }

    /**
     * Renders the Tic-Tac-Toe board from encoded form.
     */
    private static void printBoard(String encoded) {
        if (encoded == null || encoded.isBlank()) return;

        String[] rows = encoded.split("/");
        System.out.println("Board:");

        for (int r = 0; r < 3; r++) {
            String row = rows.length > r ? rows[r] : "...";
            for (int c = 0; c < 3; c++) {
                char ch = c < row.length() ? row.charAt(c) : '.';
                System.out.print(" " + (ch == '.' ? ' ' : ch) + " ");
                if (c < 2) System.out.print("|");
            }
            System.out.println();
            if (r < 2) System.out.println("---+---+---");
        }
    }

    /**
     * Program entry point.
     * Optional arguments: host port
     */
    public static void main(String[] args) throws Exception {
        String host = DEFAULT_HOST;
        int port = DEFAULT_PORT;

        if (args.length >= 1) host = args[0];
        if (args.length >= 2) port = Integer.parseInt(args[1]);

        new TicTacToeClient(host, port).start();
    }
}
