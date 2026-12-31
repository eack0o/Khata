package com.khata.expensetracker.sync;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Runs pending cloud sync when connectivity returns. */
public final class SyncJobService extends JobService {
    @Override
    public boolean onStartJob(final JobParameters params) {
        SyncManager.syncAsync(this, new SyncManager.Callback() {
            @Override
            public void onComplete(boolean ok, String message) {
                jobFinished(params, !ok);
            }
        });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
