package com.blinkgpt.app;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

final class MigrationPreview {
    private static final List<String> TRANSACTION_TYPES = Arrays.asList(
        "buy", "sell", "deposit", "withdrawal", "dividend", "fee", "tax", "credit", "other");
    private static final int DISPLAY_LIMIT = 25;

    record Issue(String section, int row, String reason) {}
    record Summary(int holdings, int readyHoldings, int transactions, int readyTransactions,
                   int issueCount, List<Issue> issues) {}

    static Summary inspect(JSONObject portfolio) {
        JSONArray holdings = portfolio.optJSONArray("holdings");
        JSONArray transactions = portfolio.optJSONArray("transactions");
        boolean datedSnapshot = validDate(portfolio.optString("asOf"));
        Map<String, Integer> positions = counts(holdings, true);
        Map<String, Integer> references = counts(transactions, false);
        List<Issue> issues = new ArrayList<>();
        int holdingCount = length(holdings);
        int transactionCount = length(transactions);
        int readyHoldings = 0;
        int readyTransactions = 0;
        int issueCount = 0;
        for (int i = 0; i < holdingCount; i++) {
            JSONObject row = holdings.optJSONObject(i);
            String reason = holdingIssue(row, datedSnapshot, positions);
            if (reason == null) readyHoldings++;
            else {
                issueCount++;
                addIssue(issues, "Holding", i + 1, reason);
            }
        }
        for (int i = 0; i < transactionCount; i++) {
            JSONObject row = transactions.optJSONObject(i);
            String reason = transactionIssue(row, references);
            if (reason == null) readyTransactions++;
            else {
                issueCount++;
                addIssue(issues, "Transaction", i + 1, reason);
            }
        }
        if (holdings == null && portfolio.has("holdings")) {
            issueCount++;
            addIssue(issues, "Holdings", 0, "Expected a list of records.");
        }
        if (transactions == null && portfolio.has("transactions")) {
            issueCount++;
            addIssue(issues, "Transactions", 0, "Expected a list of records.");
        }
        return new Summary(holdingCount, readyHoldings, transactionCount, readyTransactions,
            issueCount, Collections.unmodifiableList(issues));
    }

    private static String holdingIssue(JSONObject row, boolean dated, Map<String, Integer> positions) {
        if (row == null) return "Invalid record.";
        if (!dated) return "Snapshot date needs review.";
        if (!validSymbol(row.optString("symbol"))) return "Ticker needs review.";
        if (!knownCurrency(row)) return "Currency needs review.";
        if (positions.getOrDefault(positionKey(row), 0) > 1) return "Duplicate ticker and currency.";
        if (row.isNull("quantity") || !decimal(row, "quantity", false) ||
            !decimal(row, "value", false) || !decimal(row, "cost", false)) {
            return "Shares, value or cost need review.";
        }
        return null;
    }

    private static String transactionIssue(JSONObject row, Map<String, Integer> references) {
        if (row == null) return "Invalid record.";
        if (!validDate(row.optString("date"))) return "Date needs review.";
        if (!knownCurrency(row)) return "Currency needs review.";
        String type = row.optString("type");
        if (!TRANSACTION_TYPES.contains(type)) return "Transaction type needs review.";
        boolean trade = type.equals("buy") || type.equals("sell");
        String symbol = row.isNull("symbol") ? "" : row.optString("symbol");
        if ((trade || !symbol.isEmpty()) && !validSymbol(symbol)) return "Ticker needs review.";
        if ((trade && row.isNull("quantity")) || !decimal(row, "quantity", false) ||
            !decimal(row, "averagePrice", false) || !decimal(row, "amount", true) ||
            !decimal(row, "fee", true) || !decimal(row, "cashBalance", true)) {
            return "Shares or amounts need review.";
        }
        String reference = reference(row);
        if (reference.isEmpty()) return "Transaction reference is missing.";
        if (references.getOrDefault(reference, 0) > 1) return "Duplicate transaction reference.";
        return null;
    }

    private static Map<String, Integer> counts(JSONArray rows, boolean holdings) {
        Map<String, Integer> counts = new HashMap<>();
        for (int i = 0; i < length(rows); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row != null) {
                String key = holdings ? positionKey(row) : reference(row);
                counts.merge(key, 1, Integer::sum);
            }
        }
        return counts;
    }

    private static String reference(JSONObject row) {
        return row.isNull("reference") ? "" : row.optString("reference").trim();
    }

    private static String positionKey(JSONObject row) {
        return row.optString("symbol") + "|" + row.optString("currency");
    }

    private static int length(JSONArray rows) {
        return rows == null ? 0 : rows.length();
    }

    private static boolean knownCurrency(JSONObject row) {
        String currency = row.optString("currency");
        return currency.equals("USD") || currency.equals("ILS");
    }

    private static boolean validSymbol(String symbol) {
        return symbol.matches("[A-Z0-9][A-Z0-9.-]{0,19}");
    }

    private static boolean validDate(String value) {
        if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) return false;
        try {
            LocalDate.parse(value);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    private static boolean decimal(JSONObject row, String key, boolean signed) {
        if (row.isNull(key)) return true;
        String raw = row.optString(key);
        if (!raw.matches("[+-]?[0-9]{1,40}(\\.[0-9]{1,40})?([eE][+-]?[0-9]{1,3})?")) return false;
        BigDecimal value = new BigDecimal(raw).stripTrailingZeros();
        return (signed || value.signum() >= 0) && value.scale() <= 12 &&
            value.precision() - value.scale() <= 18;
    }

    static JSONObject payload(JSONObject portfolio, boolean holdings) throws Exception {
        Summary preview = inspect(portfolio);
        JSONArray source = portfolio.optJSONArray(holdings ? "holdings" : "transactions");
        int count = length(source);
        if (count == 0 || count != (holdings ? preview.readyHoldings() : preview.readyTransactions())) {
            throw new IllegalArgumentException("Resolve the flagged rows before starting migration.");
        }
        if (count > (holdings ? 500 : 1000)) {
            throw new IllegalArgumentException("This import exceeds the single-review row limit.");
        }
        JSONArray normalized = new JSONArray();
        for (int i = 0; i < count; i++) {
            JSONObject input = source.getJSONObject(i);
            JSONObject row = new JSONObject().put("currency", input.getString("currency"));
            if (!input.isNull("symbol") && !input.optString("symbol").isEmpty()) {
                row.put("symbol", input.getString("symbol"));
            }
            if (holdings) {
                copyDecimals(input, row, "quantity", "value", "cost");
            } else {
                row.put("date", input.getString("date")).put("type", input.getString("type"));
                byte[] bytes = MessageDigest.getInstance("SHA-256")
                    .digest(("blink-import-v1:" + reference(input)).getBytes(StandardCharsets.UTF_8));
                row.put("reference", "blink-v1-" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
                copyDecimals(input, row, "quantity", "amount", "averagePrice", "fee", "cashBalance");
            }
            normalized.put(row);
        }
        if (!holdings) return new JSONObject().put("transactions", normalized);
        return new JSONObject().put("asOf", portfolio.getString("asOf"))
            .put("source", "Blink GPT local import").put("holdings", normalized);
    }

    private static void copyDecimals(JSONObject input, JSONObject row, String... fields) throws Exception {
        for (String field : fields) {
            if (!input.isNull(field)) row.put(field, new BigDecimal(input.optString(field)).stripTrailingZeros().toPlainString());
        }
    }

    private static void addIssue(List<Issue> issues, String section, int row, String reason) {
        if (issues.size() < DISPLAY_LIMIT) issues.add(new Issue(section, row, reason));
    }

    private MigrationPreview() {}
}
