package com.blinkgpt.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.widget.LinearLayout;
import java.math.BigDecimal;
import java.text.DateFormat;
import java.time.LocalDate;
import java.util.Date;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

final class SyncPage {
    private final MainActivity activity;
    private final PortfolioSync sync;

    SyncPage(MainActivity activity) {
        this.activity = activity;
        sync = new PortfolioSync(activity);
    }

    boolean linked() {
        return sync.linked();
    }

    void settings() {
        LinearLayout card = activity.card(activity.root);
        label(card, linked() ? "Account linked" : "Link your Blink GPT account", true);
        activity.portfolioSyncStatus = activity.text(activity.portfolioSyncMessage, 14, MainActivity.MUTED, false);
        card.addView(activity.portfolioSyncStatus);
        if (linked()) {
            long timestamp = sync.lastSyncMillis();
            if (timestamp > 0) label(card, activity.local("Last sync") + " " +
                DateFormat.getDateTimeInstance().format(new Date(timestamp)), false);
            activity.button(card, "Sync now", this::refreshNow);
            activity.button(card, "Review pending updates", this::pendingUpdates);
            activity.button(card, "Revoke this device", () -> new AlertDialog.Builder(activity)
                .setTitle(activity.local("Revoke this device"))
                .setMessage(activity.local("This removes this device's session and cached cloud records."))
                .setNegativeButton(activity.local("Cancel"), null)
                .setPositiveButton(activity.local("Revoke"), (dialog, button) -> run(true, () -> {
                    sync.revoke();
                    PortfolioSyncWorker.schedule(activity, false);
                    return null;
                })).show());
        }
        if (!linked() || sync.pendingLink()) {
            activity.button(card, sync.pendingLink() ? "Reopen approval page" : "Link account",
                () -> run(true, sync::beginLink));
            if (sync.pendingLink()) {
                activity.button(card, "Finish linking", () -> run(true, this::finishAndSync));
                activity.button(card, "Start a new link", () -> run(true, sync::restartLink));
            }
        } else {
            activity.button(card, "Relink account", () -> run(true, sync::beginLink));
        }
    }

    void refreshNow() {
        if(!linked()){activity.screen("Portfolio sync");return;}
        run(true,()->{
            sync.refreshPortfolio();
            activity.runOnUiThread(()->{
                if(activity.isFinishing() || activity.isDestroyed()) return;
                if(activity.marketEnabled()) activity.requestQuotes(true);
                else activity.toast("Saved records synced. Enable market prices to refresh valuations.");
            });
            return null;
        });
    }

    void refreshOnResume() {
        if (sync.pendingLink() || linked() && System.currentTimeMillis() - sync.lastSyncMillis() >= 44000) {
            run(false, () -> {
                if (sync.pendingLink()) return finishAndSync();
                sync.refreshPortfolio();
                return null;
            });
        }
    }

    void showHome() {
        JSONObject snapshot = sync.cachedPortfolio();
        if (snapshot == null || snapshot.isNull("holdings")) return;
        JSONObject holdings = snapshot.optJSONObject("holdings");
        JSONArray rows = holdings == null ? null : holdings.optJSONArray("holdings");
        if (rows == null || rows.length() == 0) return;
        java.util.Map<String, BigDecimal> totals = new java.util.TreeMap<>();
        int missing = 0;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject position = rows.optJSONObject(i);
            if (position == null) continue;
            BigDecimal value = decimal(position, "value");
            String currency = position.optString("currency");
            if (value == null || !currency.equals("USD") && !currency.equals("ILS")) {
                missing++;
                continue;
            }
            totals.merge(currency, value, BigDecimal::add);
        }
        LinearLayout card = activity.card(activity.root);
        label(card, missing == 0 ? "Shared snapshot" : "Partial shared snapshot", true);
        for (var entry : totals.entrySet()) {
            activity.label(card, entry.getKey() + " " + money(entry.getValue()), 27, MainActivity.ACCENT, true);
        }
        if (totals.isEmpty()) label(card, "No confirmed valuation yet", false);
        label(card, holdings.optString("asOf") + " · " + holdings.optString("source"), false);
        activity.button(card, "View shared portfolio", () -> activity.screen("Portfolio"));
    }

    private static BigDecimal decimal(JSONObject object, String field) {
        try {
            return object.isNull(field) ? null : new BigDecimal(object.optString(field));
        } catch (NumberFormatException error) {
            return null;
        }
    }

    private static String money(BigDecimal value) {
        return value.setScale(2, java.math.RoundingMode.HALF_EVEN).toPlainString();
    }

    void showPortfolio() {
        JSONObject snapshot = sync.cachedPortfolio();
        if (snapshot == null) return;
        LinearLayout card = activity.card(activity.root);
        label(card, "Shared portfolio", true);
        showHistory(card, snapshot.optJSONArray("holdingsHistory"));
        JSONObject holdings = snapshot.optJSONObject("holdings");
        JSONArray rows = holdings == null ? null : holdings.optJSONArray("holdings");
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            BigDecimal value = decimal(row, "value");
            BigDecimal cost = decimal(row, "cost");
            String currency = row.optString("currency");
            boolean knownCurrency = currency.equals("USD") || currency.equals("ILS");
            label(card, row.optString("symbol") + " · " +
                (value == null || !knownCurrency ? "—" : currency + " " + money(value)), true);
            if (value != null && cost != null && knownCurrency) {
                BigDecimal change = value.subtract(cost);
                int color = change.signum() >= 0 ? MainActivity.ACCENT : 0xffffb4ac;
                activity.label(card, activity.local("Snapshot gain / loss") + " · " + currency + " " +
                    (change.signum() > 0 ? "+" : "") + money(change), 13, color, false);
            }
        }
        JSONArray transactions = snapshot.optJSONArray("transactions");
        if (transactions != null) label(card, activity.local("Transactions") + " " + transactions.length(), false);
        JSONObject plan = snapshot.optJSONObject("plan");
        if (plan != null) label(card, activity.local("Monthly investment plan") + " · " +
            plan.optString("currency") + " " + plan.optString("monthlyBudget"), false);
    }

    private void showHistory(LinearLayout card, JSONArray history) {
        if (history == null || history.length() == 0) return;
        JSONObject latest = history.optJSONObject(history.length() - 1);
        if (latest == null) return;
        final LocalDate asOf;
        try {
            asOf = LocalDate.parse(latest.optString("asOf"));
        } catch (java.time.format.DateTimeParseException error) {
            return;
        }
        label(card, "Recorded securities value", true);
        LinearLayout ranges = new LinearLayout(activity);
        card.addView(ranges);
        LinearLayout chart = activity.column();
        card.addView(chart);
        String[] labels = {"1D", "1W", "1M", "1Y", "All"};
        long[] days = {1, 7, 30, 365, Long.MAX_VALUE};
        for (int i = 0; i < labels.length; i++) {
            final long range = days[i];
            android.widget.Button button = new android.widget.Button(activity, null,
                android.R.attr.borderlessButtonStyle);
            button.setText(activity.local(labels[i]));
            button.setTextColor(MainActivity.ACCENT);
            button.setAllCaps(false);
            button.setPadding(0, 0, 0, 0);
            ranges.addView(button, new LinearLayout.LayoutParams(0, activity.dp(48), 1));
            button.setOnClickListener(view -> {
                for (int index = 0; index < ranges.getChildCount(); index++) ranges.getChildAt(index).setSelected(false);
                view.setSelected(true);
                renderHistory(chart, history, range == Long.MAX_VALUE ? "" : asOf.minusDays(range).toString());
            });
        }
        ranges.getChildAt(labels.length - 1).performClick();
    }

    private void renderHistory(LinearLayout chart, JSONArray history, String firstDate) {
        chart.removeAllViews();
        for (String currency : new String[]{"USD", "ILS"}) {
            JSONArray values = new JSONArray();
            String first = "";
            String last = "";
            String value = "";
            for (int i = 0; i < history.length(); i++) {
                JSONObject row = history.optJSONObject(i);
                if (row == null || row.optInt("missing") != 0) continue;
                String date = row.optString("asOf");
                JSONObject totals = row.optJSONObject("totals");
                if (date.compareTo(firstDate) < 0 || totals == null || totals.isNull(currency)) continue;
                if (first.isEmpty()) first = date;
                last = date;
                value = totals.optString(currency);
                values.put(new JSONObject(java.util.Collections.singletonMap("value", value)));
            }
            if (values.length() == 0) continue;
            label(chart, currency + " " + value + " · " + last, false);
            if (values.length() > 1) {
                chart.addView(new HomeUi.Sparkline(activity, values),
                    new LinearLayout.LayoutParams(-1, activity.dp(96)));
                label(chart, first + " – " + last, false);
            }
        }
        if (chart.getChildCount() == 0) label(chart, "No complete snapshots in this range.", false);
    }

    void showAnalyses() {
        if (linked()) {
            LinearLayout updates = activity.card(activity.root);
            activity.button(updates, "Review pending updates", this::pendingUpdates);
        }
        JSONObject snapshot = sync.cachedPortfolio();
        if (snapshot == null) return;
        JSONArray analyses = snapshot.optJSONArray("analyses");
        if (analyses != null && analyses.length() > 0) {
            LinearLayout card = activity.card(activity.root);
            label(card, "Saved ChatGPT analyses", true);
            JSONObject latest = analyses.optJSONObject(analyses.length() - 1);
            if (latest != null) {
                label(card, latest.optString("asOf") + " · " + activity.local("Unverified analysis"), false);
                String summary = latest.optString("summary");
                label(card, summary.length() > 360 ? summary.substring(0, 360) + "…" : summary, false);
                activity.button(card, "Read latest analysis", () -> analysisDialog(latest));
            }
            if (analyses.length() > 1) {
                activity.button(card, "Browse past analyses", () -> {
                    String[] titles = new String[analyses.length()];
                    for (int i = 0; i < titles.length; i++) {
                        JSONObject item = analyses.optJSONObject(titles.length - 1 - i);
                        if (item == null) continue;
                        String summary = item.optString("summary");
                        titles[i] = item.optString("asOf") + " · " +
                            (summary.length() > 72 ? summary.substring(0, 72) + "…" : summary);
                    }
                    new AlertDialog.Builder(activity).setTitle(activity.local("Saved ChatGPT analyses"))
                        .setItems(titles, (dialog, selected) ->
                            analysisDialog(analyses.optJSONObject(titles.length - 1 - selected)))
                        .setNegativeButton(activity.local("Close"), null).show();
                });
            }
        }
        JSONObject workspace = snapshot.optJSONObject("workspace");
        if (workspace != null) {
            LinearLayout card = activity.card(activity.root);
            label(card, "Investor workspace", true);
            JSONArray watchlist = workspace.optJSONArray("watchlist");
            if (watchlist != null && watchlist.length() > 0) label(card, arrayText(watchlist), false);
            activity.button(card, "View calendar, goals and journal", () -> {
                StringBuilder details = new StringBuilder();
                appendWorkspace(details, workspace);
                new AlertDialog.Builder(activity).setTitle(activity.local("Investor workspace"))
                    .setMessage(details.toString()).setPositiveButton(activity.local("Close"), null).show();
            });
        }
    }

    private void analysisDialog(JSONObject analysis) {
        if (analysis == null) return;
        new AlertDialog.Builder(activity).setTitle(activity.local("Saved ChatGPT analysis"))
            .setMessage(proposalDetails("analysis.save", analysis))
            .setPositiveButton(activity.local("Close"), null).show();
    }

    void showTransactions() {
        JSONObject snapshot = sync.cachedPortfolio();
        JSONArray transactions = snapshot == null ? null : snapshot.optJSONArray("transactions");
        if (transactions == null || transactions.length() == 0) return;
        LinearLayout card = activity.card(activity.root);
        label(card, "Shared transactions", true);
        activity.button(card, "Browse shared transactions", () -> {
            java.util.List<Integer> order = HomeUi.recentIndices(transactions, transactions.length());
            String[] rows = new String[order.size()];
            for (int i = 0; i < rows.length; i++) {
                JSONObject row = transactions.optJSONObject(order.get(i));
                String amount = row.isNull("amount") ? "—" : row.optString("currency") + " " + row.optString("amount");
                String symbol = row.isNull("symbol") ? "" : row.optString("symbol") + " · ";
                rows[i] = row.optString("date") + " · " + activity.local(row.optString("type")) +
                    " · " + symbol + amount;
            }
            new AlertDialog.Builder(activity).setTitle(activity.local("Shared transactions"))
                .setItems(rows, (dialog, selected) -> {
                    JSONObject row = transactions.optJSONObject(order.get(selected));
                    StringBuilder details = new StringBuilder(rows[selected]);
                    for (String field : new String[]{"quantity", "averagePrice", "fee", "cashBalance"}) {
                        if (!row.isNull(field)) details.append((char) 10).append(activity.local(field))
                            .append(": ").append(row.optString(field));
                    }
                    new AlertDialog.Builder(activity).setMessage(details.toString())
                        .setPositiveButton(activity.local("Close"), null).show();
                }).setNegativeButton(activity.local("Close"), null).show();
        });
    }

    void showPlan() {
        JSONObject snapshot = sync.cachedPortfolio();
        JSONObject plan = snapshot == null ? null : snapshot.optJSONObject("plan");
        if (plan == null) return;
        LinearLayout card = activity.card(activity.root);
        label(card, "Shared monthly plan", true);
        label(card, plan.optString("currency") + " " + plan.optString("monthlyBudget"), false);
        JSONArray targets = plan.optJSONArray("targets");
        for (int i = 0; targets != null && i < targets.length(); i++) {
            JSONObject item = targets.optJSONObject(i);
            if (item != null) label(card, item.optString("symbol") + " · " +
                BigDecimal.valueOf(item.optInt("basisPoints"), 2).stripTrailingZeros().toPlainString() + "%", false);
        }
    }

    void proposePlan(JSONObject plan, Set<String> excluded) {
        JSONObject snapshot = sync.cachedPortfolio();
        if (snapshot == null) {
            activity.toast("Sync the shared portfolio before preparing an update.");
            return;
        }
        try {
            JSONObject allocations = plan.getJSONObject("targets");
            JSONArray targets = new JSONArray();
            int sum = 0;
            for (var names = allocations.keys(); names.hasNext();) {
                String symbol = names.next();
                double exact = allocations.getDouble(symbol) * 10000.0;
                int points = (int) Math.round(exact);
                if (Math.abs(points - exact) > 0.000001 || points <= 0) throw new IllegalArgumentException();
                sum += points;
                targets.put(new JSONObject().put("symbol", symbol).put("basisPoints", points));
            }
            if (sum != 10000) throw new IllegalArgumentException();
            JSONObject payload = new JSONObject().put("currency", "USD")
                .put("monthlyBudget", new BigDecimal(plan.getString("budget")).stripTrailingZeros().toPlainString())
                .put("targets", targets).put("excluded", new JSONArray(excluded));
            int revision = snapshot.getInt("revision");
            new AlertDialog.Builder(activity)
                .setTitle(activity.local("Prepare private review?"))
                .setMessage(activity.local("Approving the proposal replaces the shared monthly plan."))
                .setNegativeButton(activity.local("Cancel"), null)
                .setPositiveButton(activity.local("Prepare review"), (dialog, button) ->
                    prepareProposal("plan.replace", payload, revision)).show();
        } catch (Exception error) {
            activity.toast("Review the budget and use allocations of up to two decimal places.");
        }
    }

    void proposeMigration(boolean holdings) {
        JSONObject snapshot = sync.cachedPortfolio();
        if (snapshot == null) {
            activity.toast("Sync the shared portfolio before starting migration.");
            return;
        }
        final JSONObject record;
        try {
            record = MigrationPreview.payload(activity.data, holdings);
        } catch (Exception error) {
            activity.toast(error.getMessage());
            return;
        }
        new AlertDialog.Builder(activity)
            .setTitle(activity.local("Prepare private review?"))
            .setMessage(activity.local(holdings
                ? "This stages the holdings for private review. Approving replaces the shared holdings snapshot."
                : "This stages the transactions for private review. Approving adds the transactions to the shared portfolio."))
            .setNegativeButton(activity.local("Cancel"), null)
            .setPositiveButton(activity.local("Prepare review"), (dialog, button) -> prepareProposal(holdings ? "holdings.replace" : "transactions.import",
                    record, snapshot.optInt("revision"))).show();
    }

    private void pendingUpdates() {
        run(true, () -> {
            JSONArray proposals = sync.pendingProposals().getJSONArray("proposals");
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (proposals.length() == 0) {
                    activity.toast("No pending updates.");
                    return;
                }
                String[] titles = new String[proposals.length()];
                String[] ids = new String[proposals.length()];
                for (int i = 0; i < titles.length; i++) {
                    JSONObject proposal = proposals.optJSONObject(i);
                    titles[i] = activity.local(operationTitle(proposal.optString("operation")));
                    ids[i] = proposal.optString("id");
                }
                new AlertDialog.Builder(activity).setTitle(activity.local("Pending updates"))
                    .setItems(titles, (dialog, selected) -> openProposal(ids[selected]))
                    .setNegativeButton(activity.local("Cancel"), null).show();
            });
            return null;
        });
    }

    private void prepareProposal(String operation, JSONObject payload, int revision) {
        run(true, () -> {
            String id = sync.propose(operation, payload, revision);
            showProposal(id, sync.proposal(id));
            return null;
        });
    }

    private void openProposal(String id) {
        run(true, () -> {
            showProposal(id, sync.proposal(id));
            return null;
        });
    }

    private void showProposal(String id, JSONObject preview) throws Exception {
        JSONObject request = preview.getJSONObject("request");
        JSONObject payload = request.getJSONObject("payload");
        String operation = request.getString("operation");
        String content = proposalDetails(operation, payload);
        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            AlertDialog.Builder dialog = new AlertDialog.Builder(activity)
                .setTitle(activity.local(operationTitle(operation)))
                .setMessage(content)
                .setNegativeButton(activity.local("Cancel"), null);
            if (!preview.optBoolean("applied")) {
                dialog.setPositiveButton(activity.local("Approve this update"), (prompt, button) ->
                    run(true, () -> {
                        sync.approveProposal(id);
                        activity.runOnUiThread(() -> activity.toast("Shared portfolio updated."));
                        return null;
                    }));
            }
            dialog.show();
        });
    }

    private String operationTitle(String operation) {
        return switch (operation) {
            case "holdings.replace" -> "Replace shared holdings";
            case "transactions.import" -> "Import shared transactions";
            case "plan.replace" -> "Replace shared monthly plan";
            case "analysis.save" -> "Save ChatGPT analysis";
            case "workspace.replace" -> "Replace investor workspace";
            default -> "Portfolio update";
        };
    }

    private String proposalDetails(String operation, JSONObject payload) {
        StringBuilder text = new StringBuilder();
        if (operation.equals("holdings.replace")) {
            text.append(activity.local("Snapshot date")).append(": ").append(payload.optString("asOf")).append('\n');
            text.append(activity.local("Source")).append(": ").append(payload.optString("source")).append("\n\n");
        } else if (operation.equals("plan.replace")) {
            text.append(activity.local("Monthly investment plan")).append(": ")
                .append(payload.optString("currency")).append(' ').append(payload.optString("monthlyBudget")).append("\n\n");
            JSONArray excluded = payload.optJSONArray("excluded");
            if (excluded != null) text.append(activity.local("Excluded tickers")).append(": ")
                .append(arrayText(excluded)).append("\n\n");
        } else if (operation.equals("analysis.save")) {
            text.append(payload.optString("asOf")).append(" · ").append(activity.local("Unverified analysis")).append("\n\n");
            text.append(payload.optString("summary")).append("\n\n");
            for (String field : new String[]{"findings", "risks", "actions", "sources"}) {
                JSONArray entries = payload.optJSONArray(field);
                if (entries != null && entries.length() > 0) text.append(activity.local(field))
                    .append(": ").append(arrayText(entries)).append("\n\n");
            }
            return text.toString();
        }
        String rowsKey = switch (operation) {
            case "holdings.replace" -> "holdings";
            case "transactions.import" -> "transactions";
            case "plan.replace" -> "targets";
            default -> null;
        };
        if (rowsKey == null) {
            appendWorkspace(text, payload);
            return text.toString();
        }
        JSONArray rows = payload.optJSONArray(rowsKey);
        if (rows == null || rows.length() == 0) {
            return text.append(activity.local("No rows.")).toString();
        }
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            text.append(i + 1).append(". ");
            boolean first = true;
            for (String key : new String[]{"date", "type", "symbol", "currency", "amount", "quantity",
                "averagePrice", "fee", "cashBalance", "value", "cost", "basisPoints"}) {
                if (row.isNull(key)) continue;
                if (!first) text.append(" · ");
                if (java.util.Arrays.asList("quantity", "averagePrice", "fee", "cashBalance", "value", "cost").contains(key)) {
                    text.append(activity.local(key)).append(' ');
                }
                if (key.equals("basisPoints")) {
                    text.append(BigDecimal.valueOf(row.optInt(key), 2).toPlainString()).append('%');
                } else text.append(row.optString(key));
                first = false;
            }
            text.append('\n');
        }
        return text.toString();
    }

    private void appendWorkspace(StringBuilder text, JSONObject payload) {
        JSONObject profile = payload.optJSONObject("profile");
        if (profile != null) for (String field : new String[]{"baseCurrency", "horizon", "riskPreference"}) {
            if (!profile.isNull(field)) text.append(activity.local(field)).append(": ")
                .append(profile.optString(field)).append('\n');
        }
        JSONArray watchlist = payload.optJSONArray("watchlist");
        if (watchlist != null) text.append(activity.local("Watchlist")).append(": ").append(arrayText(watchlist)).append('\n');
        for (String section : new String[]{"calendar", "goals", "journal"}) {
            JSONArray rows = payload.optJSONArray(section);
            if (rows == null || rows.length() == 0) continue;
            text.append('\n').append(activity.local(section)).append('\n');
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null) continue;
                for (String key : new String[]{"date", "title", "source", "currency", "targetAmount", "targetDate", "text"}) {
                    if (!row.isNull(key)) text.append(row.optString(key)).append(' ');
                }
                text.append('\n');
            }
        }
    }

    private static String arrayText(JSONArray values) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < values.length(); i++) {
            if (i > 0) text.append(" · ");
            text.append(values.optString(i));
        }
        return text.toString();
    }

    private Uri finishAndSync() throws Exception {
        sync.finishLink();
        PortfolioSyncWorker.schedule(activity, true);
        sync.refreshPortfolio();
        return null;
    }

    private void label(LinearLayout card, String message, boolean heading) {
        activity.label(card, message, heading ? 18 : 14, heading ? MainActivity.FG : MainActivity.MUTED, heading);
    }

    private int cachedRevision() {
        JSONObject snapshot = sync.cachedPortfolio();
        return snapshot == null ? -1 : snapshot.optInt("revision", -1);
    }

    private void run(boolean notify, Task task) {
        if (activity.portfolioSyncBusy) {
            if (notify && !activity.tab.equals("Portfolio sync")) activity.toast("Checking sync…");
            return;
        }
        activity.portfolioSyncBusy = true;
        activity.showPortfolioSyncStatus("Checking sync…");
        activity.portfolioSyncIo.execute(() -> {
            int before = notify ? -1 : cachedRevision();
            Uri next = null;
            String failure = null;
            try {
                next = task.run();
            } catch (Exception error) {
                failure = syncFailure(error);
            }
            Uri destination = next;
            String message = failure;
            boolean shouldRender = notify || before != cachedRevision();
            activity.runOnUiThread(() -> {
                activity.portfolioSyncBusy = false;
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (message != null) {
                    activity.showPortfolioSyncStatus(message);
                    if (notify && !activity.tab.equals("Portfolio sync")) activity.toast(message);
                    return;
                }
                activity.showPortfolioSyncStatus(destination == null ? "" : "Approve in your browser, then return here.");
                if (destination != null) {
                    try {
                        activity.startActivity(new Intent(Intent.ACTION_VIEW, destination));
                    } catch (android.content.ActivityNotFoundException error) {
                        activity.toast("Open a browser to continue.");
                    }
                } else if (shouldRender && java.util.Arrays.asList("Home", "Portfolio sync", "Migration preview", "Portfolio", "Insights", "Activity", "Plan", "Holding details", "Data quality", "Portfolio history").contains(activity.tab)) {
                    activity.screen(activity.tab);
                }
            });
        });
    }

    private String syncFailure(Exception error) {
        if (error instanceof PortfolioSync.SyncException) return error.getMessage();
        if (error instanceof javax.net.ssl.SSLException) return "Secure connection to the sync server failed.";
        if (error instanceof java.net.SocketTimeoutException) return "The sync server did not respond in time.";
        if (error instanceof java.net.UnknownHostException || error instanceof java.net.ConnectException) {
            return "The app could not reach the sync server.";
        }
        return "Could not complete portfolio sync.";
    }

    private interface Task {
        Uri run() throws Exception;
    }
}
