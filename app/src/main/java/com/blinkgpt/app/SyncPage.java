package com.blinkgpt.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.widget.LinearLayout;
import java.text.DateFormat;
import java.util.Date;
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
        if (linked()) {
            long timestamp = sync.lastSyncMillis();
            if (timestamp > 0) label(card, activity.local("Last sync") + " " +
                DateFormat.getDateTimeInstance().format(new Date(timestamp)), false);
            activity.button(card, "Sync now", () -> run(true, () -> {
                sync.refreshPortfolio();
                return null;
            }));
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
            activity.button(card, "Link account", () -> run(true, sync::beginLink));
            if (sync.pendingLink()) {
                activity.button(card, "Finish linking", () -> run(true, this::finishAndSync));
            }
        } else {
            activity.button(card, "Relink account", () -> run(true, sync::beginLink));
        }
    }

    void refreshOnResume() {
        if (sync.pendingLink() || linked() && System.currentTimeMillis() - sync.lastSyncMillis() > 60000) {
            run(false, () -> {
                if (sync.pendingLink()) return finishAndSync();
                sync.refreshPortfolio();
                return null;
            });
        }
    }

    void showPortfolio() {
        JSONObject snapshot = sync.cachedPortfolio();
        if (snapshot == null) return;
        LinearLayout card = activity.card(activity.root);
        label(card, "Shared portfolio", true);
        JSONObject holdings = snapshot.optJSONObject("holdings");
        JSONArray rows = holdings == null ? null : holdings.optJSONArray("holdings");
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            String value = row.isNull("value") ? "—" : row.optString("currency") + " " + row.optString("value");
            label(card, row.optString("symbol") + " · " + value, false);
        }
        JSONArray transactions = snapshot.optJSONArray("transactions");
        if (transactions != null) label(card, activity.local("Transactions") + " " + transactions.length(), false);
        JSONObject plan = snapshot.optJSONObject("plan");
        if (plan != null) label(card, activity.local("Monthly investment plan") + " · " +
            plan.optString("currency") + " " + plan.optString("monthlyBudget"), false);
    }

    void showAnalyses() {
        JSONObject snapshot = sync.cachedPortfolio();
        if (snapshot == null) return;
        JSONArray analyses = snapshot.optJSONArray("analyses");
        if (analyses == null || analyses.length() == 0) return;
        LinearLayout card = activity.card(activity.root);
        label(card, "Saved ChatGPT analyses", true);
        for (int i = analyses.length() - 1; i >= Math.max(0, analyses.length() - 10); i--) {
            JSONObject analysis = analyses.optJSONObject(i);
            if (analysis == null) continue;
            label(card, analysis.optString("asOf") + " · " + activity.local("Unverified analysis"), false);
            label(card, analysis.optString("summary"), false);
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
                ? "This sends the holdings to a private review page. Approving replaces the shared holdings snapshot."
                : "This sends the transactions to a private review page. Approving adds the transactions to the shared portfolio."))
            .setNegativeButton(activity.local("Cancel"), null)
            .setPositiveButton(activity.local("Prepare review"), (dialog, button) -> run(true, () ->
                sync.propose(holdings ? "holdings.replace" : "transactions.import",
                    record, snapshot.getInt("revision")))).show();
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

    private void run(boolean notify, Task task) {
        if (activity.portfolioSyncBusy) return;
        activity.portfolioSyncBusy = true;
        activity.io.execute(() -> {
            Uri next = null;
            String failure = null;
            try {
                next = task.run();
            } catch (Exception error) {
                failure = error instanceof PortfolioSync.SyncException
                    ? error.getMessage() : "Could not complete portfolio sync.";
            }
            Uri destination = next;
            String message = failure;
            activity.runOnUiThread(() -> {
                activity.portfolioSyncBusy = false;
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (message != null) {
                    if (notify) activity.toast(message);
                    return;
                }
                if (destination != null) {
                    try {
                        activity.startActivity(new Intent(Intent.ACTION_VIEW, destination));
                    } catch (android.content.ActivityNotFoundException error) {
                        activity.toast("Open a browser to continue.");
                    }
                } else if (java.util.Arrays.asList("Portfolio sync", "Migration preview", "Portfolio", "Insights").contains(activity.tab)) {
                    activity.screen(activity.tab);
                }
            });
        });
    }

    private interface Task {
        Uri run() throws Exception;
    }
}
