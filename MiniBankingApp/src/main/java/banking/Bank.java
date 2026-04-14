package banking;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import static spark.Spark.*;

/**
 * Bank — main entry point and REST API route definitions.
 *
 * HOW SPARK JAVA WORKS:
 * ----------------------
 * Spark is a tiny web framework. You define routes like this:
 *
 *   get("/path", (req, res) -> { return "response"; });
 *   post("/path", (req, res) -> { return "response"; });
 *
 * req = the incoming HTTP request (body, params, headers)
 * res = the outgoing HTTP response (status code, content type)
 *
 * API ENDPOINTS:
 * --------------
 *   GET    /health                   → liveness probe for Kubernetes
 *   POST   /api/accounts             → create a new account
 *   POST   /api/accounts/login       → login, get account number back
 *   GET    /api/accounts/:id/balance → check balance by account number
 *   POST   /api/transfers            → transfer money between accounts
 *   GET    /api/accounts             → list all accounts (for testing)
 */
public class Bank {

    private static final Gson GSON = new Gson();

    public static void main(String[] args) {

        // Read port from environment variable, default to 8080
        // Kubernetes sets APP_PORT via the Deployment yaml
        int port = Integer.parseInt(
            System.getenv().getOrDefault("APP_PORT", "8080")
        );
        port(port);

        // ── Middleware ─────────────────────────────────────────────────────────
        // before() runs before EVERY route handler
        // Here we set the response type to JSON for all responses
        before((req, res) -> res.type("application/json"));

        // ── Health check ───────────────────────────────────────────────────────
        // Kubernetes calls this endpoint to check if the app is alive
        // If it returns non-200, K8s restarts the pod automatically
        get("/health", (req, res) -> {
            res.status(200);
            return GSON.toJson(java.util.Map.of("status", "UP"));
        });

        // ── Create account ─────────────────────────────────────────────────────
        // POST /api/accounts
        // Request body : { "name": "alice", "passCode": 1234 }
        // Response 201 : { "success": true, "message": "Account created..." }
        // Response 400 : { "success": false, "error": "Username already exists" }
        post("/api/accounts", (req, res) -> {
            // Parse the JSON request body into a JsonObject
            JsonObject body = JsonParser.parseString(req.body()).getAsJsonObject();
            String name     = body.get("name").getAsString();
            int    passCode = body.get("passCode").getAsInt();

            var result = BankManagement.createAccount(name, passCode);

            // Set HTTP status: 201 Created on success, 400 Bad Request on failure
            res.status(result.get("success").equals(true) ? 201 : 400);
            return GSON.toJson(result);
        });

        // ── Login ──────────────────────────────────────────────────────────────
        // POST /api/accounts/login
        // Request body : { "name": "alice", "passCode": 1234 }
        // Response 200 : { "success": true, "accountNo": 1, "balance": 1000, ... }
        // Response 401 : { "success": false, "error": "Invalid username or password" }
        post("/api/accounts/login", (req, res) -> {
            JsonObject body = JsonParser.parseString(req.body()).getAsJsonObject();
            String name     = body.get("name").getAsString();
            int    passCode = body.get("passCode").getAsInt();

            var result = BankManagement.login(name, passCode);

            // 200 OK on success, 401 Unauthorized on wrong credentials
            res.status(result.get("success").equals(true) ? 200 : 401);
            return GSON.toJson(result);
        });

        // ── Get balance ────────────────────────────────────────────────────────
        // GET /api/accounts/1/balance
        // :id is a path parameter — req.params(":id") reads it
        // Response 200 : { "success": true, "accountNo": 1, "name": "alice", "balance": 1000 }
        // Response 404 : { "success": false, "error": "Account not found" }
        get("/api/accounts/:id/balance", (req, res) -> {
            // Parse the :id path parameter as an integer
            int acNo   = Integer.parseInt(req.params(":id"));
            var result = BankManagement.getBalance(acNo);

            res.status(result.get("success").equals(true) ? 200 : 404);
            return GSON.toJson(result);
        });

        // ── Transfer money ─────────────────────────────────────────────────────
        // POST /api/transfers
        // Request body : { "senderAc": 1, "receiverAc": 2, "amount": 500 }
        // Response 200 : { "success": true, "message": "Transferred 500 to account #2" }
        // Response 400 : { "success": false, "error": "Insufficient balance" }
        post("/api/transfers", (req, res) -> {
            JsonObject body = JsonParser.parseString(req.body()).getAsJsonObject();
            int senderAc    = body.get("senderAc").getAsInt();
            int receiverAc  = body.get("receiverAc").getAsInt();
            int amount      = body.get("amount").getAsInt();

            var result = BankManagement.transfer(senderAc, receiverAc, amount);

            res.status(result.get("success").equals(true) ? 200 : 400);
            return GSON.toJson(result);
        });

        // ── List all accounts ──────────────────────────────────────────────────
        // GET /api/accounts
        // Response 200 : [ { "accountNo": 1, "name": "alice", "balance": 1000 }, ... ]
        get("/api/accounts", (req, res) -> {
            res.status(200);
            return GSON.toJson(BankManagement.listAccounts());
        });

        // ── Global error handler ───────────────────────────────────────────────
        // Catches any unhandled exception and returns a clean JSON error
        // instead of an ugly HTML stack trace
        exception(Exception.class, (e, req, res) -> {
            res.status(500);
            res.body(GSON.toJson(java.util.Map.of("error", e.getMessage())));
        });

        System.out.println("[API] Banking API running on port " + port);
    }
}