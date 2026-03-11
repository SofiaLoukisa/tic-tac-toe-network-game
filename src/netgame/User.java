/*
 * Student Registration Numbers:
 * CSY23106
 * CSY23094
 * CSY24117
 */

package netgame;

/**
 * Represents a registered user in the system.

 * This class is a simple data holder (POJO) that stores:
 * - authentication data
 * - profile information
 * - game statistics

 * User objects are created and persisted by the UserStore class.
 */
public class User {

    // Unique username used for login and identification.
    public final String username;

    // Stored password hash (salted and hashed, never plain text).
    public final String passwordHash;

    // Real name provided during registration.
    public final String name;

    // Email address provided during registration.
    public final String email;

    // Optional nickname for display purposes.
    public final String nickname;

    // Total number of games won by this user.
    public int wins;

    // Total number of games lost by this user.
    public int losses;

    // Total number of games that ended in a draw.
    public int draws;

    /**
     * Creates a new User instance.
     *
     * This constructor is used both when:
     * - registering a new user (initial statistics),
     * - loading an existing user from persistent storage.

     * @param username     unique username
     * @param passwordHash hashed password value
     * @param name         user's real name
     * @param email        user's email address
     * @param nickname     optional nickname
     * @param wins         number of wins
     * @param losses       number of losses
     * @param draws        number of draws
     */
    public User(String username,
                String passwordHash,
                String name,
                String email,
                String nickname,
                int wins,
                int losses,
                int draws) {

        // Assign immutable identity and profile fields
        this.username = username;
        this.passwordHash = passwordHash;
        this.name = name;
        this.email = email;
        this.nickname = nickname;

        // Assign mutable game statistics
        this.wins = wins;
        this.losses = losses;
        this.draws = draws;
    }
}
