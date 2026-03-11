# Tic Tac Toe Network Game
### Author: Sofia Loukisa

A simple CLI client-server Tic Tac Toe game implemented in Java using TCP sockets.

This project was developed as part of the Network Computing coursework.

## Architecture

Server:
- TicTacToeServer – main server
- ClientHandler – manages each client connection
- GameSession – handles game logic
- UserStore – manages registered users

Client:
- TicTacToeClient – terminal client

Communication:
- TCP sockets
- Custom text protocol (see Protocol.java)

## Features

- User registration & login
- Multiplayer Tic Tac Toe
- Challenge system
- Client-server architecture
- Multiple concurrent clients

### ▶️ How to Run the Application (IntelliJ IDEA)

This project is already fully configured and ready to run.
No additional setup or configuration is required.

#### Steps:

1. Open the project folder **`TicTacToeNetworkGame`** in **IntelliJ IDEA**.

2. At the top-right Run configurations dropdown, you will find:

   * **TicTacToeServer**
   * **TicTacToeClient**

3. **Run the server first**:

   * Select **TicTacToeServer**
   * Click ▶️ Run
   * Wait until you see:
     `Server listening on port 12345`

4. **Run the clients**:

   * Select **TicTacToeClient**
   * Click ▶️ Run
   * Run it **twice** to open two separate clients (Player 1 & Player 2)

5. Use the available commands in the client terminals:

   * `register`
   * `login`
   * `list`
   * `challenge`
   * `accept`
   * `move`
   * etc.

⚠️ **Important:**
The server must be running **before** starting any client, otherwise a *Connection refused* error will occur.



### ✅ Notes

* All Run Configurations are already included in the project.
* The game runs locally using `127.0.0.1` on port `12345`.
* No external libraries or additional installation steps are required.

# License
This project was developed for educational purposes.

