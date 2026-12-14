package com.blinkgpt.app;

import android.content.Context;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import java.util.concurrent.TimeUnit;

public final class PortfolioSyncWorker extends Worker {
    private static final String WORK = "blink-portfolio-sync";

    public PortfolioSyncWorker(Context context, WorkerParameters parameters) {
        super(context, parameters);
    }

    static void schedule(Context context, boolean enabled) {
        WorkManager manager = WorkManager.getInstance(context);
        if (!enabled) {
            manager.cancelUniqueWork(WORK);
            return;
        }
        manager.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP,
            new PeriodicWorkRequest.Builder(PortfolioSyncWorker.class, 15, TimeUnit.MINUTES)
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build());
    }

    @Override public Result doWork() {
        PortfolioSync sync = new PortfolioSync(getApplicationContext());
        if (!sync.linked()) return Result.success();
        try {
            sync.refreshPortfolio();
            return Result.success();
        } catch (PortfolioSync.SyncException error) {
            return error.status == 401 || error.status == 404 ? Result.failure() : Result.retry();
        } catch (Exception error) {
            return Result.retry();
        }
    }
}
