package banking;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * BankManagement — all business logic.
 *
 * KEY CONCEPTS:
 * -------------
 * 1. PreparedStatement vs Statement
 *    NEVER do: "SELECT * FROM customer WHERE name = '" + name + "'"
 *    This allows SQL injection attacks. Always use PreparedStatement
 *    with ? placeholders. The driver safely escapes the values.
 *
 * 2. Transactions (setAutoCommit)
 *    By default, every SQL statement auto-commits immediately.
 *    For a money transfer we need TWO statements (debit + credit)
 *    to succeed or fail TOGETHER. So we:
 *      - Turn off auto-commit
 *      - Run both statements
 *      - commit() if both succeed
 *      - rollback() if anything fails (money is restored)
 *
 * 3. Return type Map<String, Object>
 *    Every method returns a plain Java Map. Bank.java (the route
 *    handler) converts this to JSON using Gson before sending the
 *    HTTP response.
 */
public class BankManagement {

    // ─── Create account ───────────────────────────────────────────────────────

    /**
     * Creates a new customer account with a default balance of ₹1000.
     *
     * @param name     unique username
     * @param passCode numeric password
     * @return success/error map
     */
    public static Map<String, Object> createAccount(String name, int passCode) {
        if (name == null || name.isBlank() || passCode == 0)
            return fail("Name and passCode are required");

        // PreparedStatement — the ? placeholders are filled safely by the driver
        // This prevents SQL injection (e.g. name = "'; DROP TABLE customer;--")
        try (PreparedStatement ps = DBConnection.get().prepareStatement(
                "INSERT INTO customer(cname, balance, pass_code) VALUES (?, 1000, ?)")) {

            ps.setString(1, name);     // fills first ?
            ps.setInt(2, passCode);    // fills second ?
            ps.executeUpdate();        // runs the INSERT

            return ok("Account created. Default balance: 1000");

        } catch (SQLIntegrityConstraintViolationException e) {
            // This is thrown when cname UNIQUE constraint is violated
            return fail("Username already exists");
        } catch (SQLException e) {
            return fail("DB error: " + e.getMessage());
        }
    }

    // ─── Login ────────────────────────────────────────────────────────────────

    /**
     * Validates credentials and returns account details on success.
     *
     * @param name     username
     * @param passCode numeric password
     * @return account details or error map
     */
    public static Map<String, Object> login(String name, int passCode) {
        if (name == null || name.isBlank() || passCode == 0)
            return fail("Name and passCode are required");

        try (PreparedStatement ps = DBConnection.get().prepareStatement(
                "SELECT ac_no, cname, balance FROM customer WHERE cname=? AND pass_code=?")) {

            ps.setString(1, name);
            ps.setInt(2, passCode);

            ResultSet rs = ps.executeQuery();  // runs the SELECT

            // rs.next() moves to the first row — returns false if no rows found
            if (!rs.next()) return fail("Invalid username or password");

            // Return account info — the caller (API route) will send this as JSON
            return Map.of(
                "success",   true,
                "message",   "Welcome, " + rs.getString("cname"),
                "accountNo", rs.getInt("ac_no"),
                "balance",   rs.getInt("balance")
            );

        } catch (SQLException e) {
            return fail("DB error: " + e.getMessage());
        }
    }

    // ─── Get balance ──────────────────────────────────────────────────────────

    /**
     * Returns the current balance for a given account number.
     *
     * @param acNo account number
     * @return balance details or error map
     */
    public static Map<String, Object> getBalance(int acNo) {
        try (PreparedStatement ps = DBConnection.get().prepareStatement(
                "SELECT ac_no, cname, balance FROM customer WHERE ac_no=?")) {

            ps.setInt(1, acNo);
            ResultSet rs = ps.executeQuery();

            if (!rs.next()) return fail("Account not found");

            return Map.of(
                "success",   true,
                "accountNo", rs.getInt("ac_no"),
                "name",      rs.getString("cname"),
                "balance",   rs.getInt("balance")
            );

        } catch (SQLException e) {
            return fail("DB error: " + e.getMessage());
        }
    }

    // ─── Transfer money ───────────────────────────────────────────────────────

    /**
     * Transfers money between two accounts atomically using a JDBC transaction.
     *
     * WHAT IS A TRANSACTION?
     * ----------------------
     * Imagine the app crashes after debiting the sender but before
     * crediting the receiver. The money vanishes! A transaction prevents
     * this — either BOTH operations complete, or NEITHER does.
     *
     * HOW IT WORKS:
     *   1. setAutoCommit(false) — start transaction manually
     *   2. Check sender has enough balance (FOR UPDATE locks the row)
     *   3. Check receiver exists
     *   4. Debit sender
     *   5. Credit receiver
     *   6. commit() — save both changes permanently
     *   If anything fails → rollback() — undo all changes
     *
     * @param senderAc   sender account number
     * @param receiverAc receiver account number
     * @param amount     amount to transfer
     * @return success/error map
     */
    public static Map<String, Object> transfer(int senderAc, int receiverAc, int amount) {
        if (amount <= 0)              return fail("Amount must be positive");
        if (senderAc == receiverAc)   return fail("Cannot transfer to yourself");

        Connection conn = DBConnection.get();

        try {
            // Step 1 — disable auto-commit to start a manual transaction
            conn.setAutoCommit(false);

            // Step 2 — check sender balance
            // FOR UPDATE locks the row so no other transaction can modify it
            // until we commit or rollback
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT balance FROM customer WHERE ac_no=? FOR UPDATE")) {
                ps.setInt(1, senderAc);
                ResultSet rs = ps.executeQuery();
                if (!rs.next()) {
                    conn.rollback();
                    return fail("Sender account not found");
                }
                if (rs.getInt("balance") < amount) {
                    conn.rollback();
                    return fail("Insufficient balance");
                }
            }

            // Step 3 — check receiver exists
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT ac_no FROM customer WHERE ac_no=?")) {
                ps.setInt(1, receiverAc);
                if (!ps.executeQuery().next()) {
                    conn.rollback();
                    return fail("Receiver account not found");
                }
            }

            // Step 4 — debit sender
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE customer SET balance = balance - ? WHERE ac_no=?")) {
                ps.setInt(1, amount);
                ps.setInt(2, senderAc);
                ps.executeUpdate();
            }

            // Step 5 — credit receiver
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE customer SET balance = balance + ? WHERE ac_no=?")) {
                ps.setInt(1, amount);
                ps.setInt(2, receiverAc);
                ps.executeUpdate();
            }

            // Step 6 — commit: save both changes permanently
            conn.commit();
            return ok("Transferred " + amount + " to account #" + receiverAc);

        } catch (SQLException e) {
            // Something went wrong — undo everything
            try { conn.rollback(); } catch (SQLException ignored) {}
            return fail("Transfer failed: " + e.getMessage());

        } finally {
            // Always restore auto-commit so future queries work normally
            try { conn.setAutoCommit(true); } catch (SQLException ignored) {}
        }
    }

    // ─── List all accounts ────────────────────────────────────────────────────

    /**
     * Returns all customer accounts. Useful for testing.
     *
     * @return list of account maps
     */
    public static List<Map<String, Object>> listAccounts() {
        List<Map<String, Object>> accounts = new ArrayList<>();

        try (Statement st = DBConnection.get().createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT ac_no, cname, balance FROM customer")) {

            while (rs.next()) {
                accounts.add(Map.of(
                    "accountNo", rs.getInt("ac_no"),
                    "name",      rs.getString("cname"),
                    "balance",   rs.getInt("balance")
                ));
            }

        } catch (SQLException e) {
            System.err.println("listAccounts error: " + e.getMessage());
        }

        return accounts;
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    // Builds a success response map
    private static Map<String, Object> ok(String msg) {
        return Map.of("success", true, "message", msg);
    }

    // Builds an error response map
    private static Map<String, Object> fail(String msg) {
        return Map.of("success", false, "error", msg);
    }
}