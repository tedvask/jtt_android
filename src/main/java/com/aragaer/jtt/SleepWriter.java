// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import android.annotation.TargetApi;
import android.content.Context;
import android.content.pm.PackageManager;
import android.health.connect.HealthConnectException;
import android.health.connect.HealthConnectManager;
import android.health.connect.InsertRecordsResponse;
import android.health.connect.ReadRecordsRequestUsingFilters;
import android.health.connect.ReadRecordsResponse;
import android.health.connect.RecordIdFilter;
import android.health.connect.TimeInstantRangeFilter;
import android.health.connect.datatypes.DataOrigin;
import android.health.connect.datatypes.Metadata;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.SleepSessionRecord;
import android.os.OutcomeReceiver;
import android.util.Log;

import com.aragaer.jtt.core.SleepLogic;

/* Puts a stretch of sleep into Health Connect, the system's store of health data
 * (Android 14 and newer); Google Fit reads sleep from there. */
@TargetApi(34)
class SleepWriter {
    private static final String TAG = "JTT_SLEEP";
    static final String PERMISSION = "android.permission.health.WRITE_SLEEP";

    interface Done {
        void done(String error); // null: written
    }

    static boolean hasAccess(Context context) {
        return context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    /* The id is made from the moment the sleep ended, so writing the
     * same sleep twice replaces the record instead of doubling it. */
    static void write(final Context context, final SleepLogic.Night night, final Done done) {
        insert(context, record(night, "jtt-sleep-" + night.end), new Done() {
                @Override public void done(String error) {
                    done.done(error);
                    if (error == null)
                        logStored(context, night.end - 36 * 60 * 60 * 1000L, night.end + 60 * 1000L);
                }
            });
    }

    /* For the log: our own records that begin in the given stretch, as
     * the store holds them now - one per night if all went well.  An
     * app may read back what it wrote without a permission to read. */
    private static void logStored(Context context, long from, long to) {
        final HealthConnectManager hc = context.getSystemService(HealthConnectManager.class);
        final ReadRecordsRequestUsingFilters<SleepSessionRecord> request =
            new ReadRecordsRequestUsingFilters.Builder<>(SleepSessionRecord.class)
                .setTimeRangeFilter(new TimeInstantRangeFilter.Builder()
                        .setStartTime(Instant.ofEpochMilli(from))
                        .setEndTime(Instant.ofEpochMilli(to)).build())
                .addDataOrigins(new DataOrigin.Builder()
                        .setPackageName(context.getPackageName()).build())
                .build();
        try {
            hc.readRecords(request, context.getMainExecutor(),
                    new OutcomeReceiver<ReadRecordsResponse<SleepSessionRecord>, HealthConnectException>() {
                        @Override public void onResult(ReadRecordsResponse<SleepSessionRecord> response) {
                            Log.i(TAG, "In Health Connect from us: " + response.getRecords().size() + " record(s)");
                            for (SleepSessionRecord r : response.getRecords())
                                Log.i(TAG, "  " + r.getStartTime() + " - " + r.getEndTime()
                                        + ", stages: " + r.getStages().size()
                                        + ", id " + r.getMetadata().getClientRecordId());
                        }
                        @Override public void onError(HealthConnectException e) {
                            Log.w(TAG, "Could not read our records back: " + e.getMessage());
                        }
                    });
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not read our records back: " + e.getMessage());
        }
    }

    private static SleepSessionRecord record(SleepLogic.Night night, String id) {
        final List<SleepSessionRecord.Stage> stages = new ArrayList<>();
        for (SleepLogic.Stage s : night.stages())
            stages.add(new SleepSessionRecord.Stage(
                        Instant.ofEpochMilli(s.from), Instant.ofEpochMilli(s.to),
                        s.awake ? SleepSessionRecord.StageType.STAGE_TYPE_AWAKE
                                : SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING));
        final Metadata meta = new Metadata.Builder()
            .setClientRecordId(id)
            .setRecordingMethod(Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED)
            .build();
        return new SleepSessionRecord.Builder(meta,
                Instant.ofEpochMilli(night.start), Instant.ofEpochMilli(night.end))
            .setStages(stages)
            .build();
    }

    private static void insert(Context context, SleepSessionRecord record, final Done done) {
        final HealthConnectManager hc = context.getSystemService(HealthConnectManager.class);
        if (hc == null) {
            done.done("no Health Connect on this device");
            return;
        }
        try {
            hc.insertRecords(Collections.<Record>singletonList(record), context.getMainExecutor(),
                    new OutcomeReceiver<InsertRecordsResponse, HealthConnectException>() {
                        @Override public void onResult(InsertRecordsResponse response) {
                            Log.i(TAG, "Written to Health Connect: " + response.getRecords().size()
                                    + " record, id " + response.getRecords().get(0).getMetadata().getId());
                            done.done(null);
                        }
                        @Override public void onError(HealthConnectException e) {
                            Log.w(TAG, "Health Connect refused the record", e);
                            done.done(String.valueOf(e.getMessage()));
                        }
                    });
        } catch (RuntimeException e) {
            Log.w(TAG, "Health Connect refused the record", e);
            done.done(String.valueOf(e.getMessage()));
        }
    }

    /* For a test build: write a one-minute night with an awakening and
     * take it out again, to see that Health Connect accepts our records. */
    static void selfTest(final Context context) {
        final long now = System.currentTimeMillis() / 1000 * 1000;
        final List<SleepLogic.Span> uses = new ArrayList<>();
        uses.add(new SleepLogic.Span(now - 400000, now - 300000));
        uses.add(new SleepLogic.Span(now - 200000, now - 190000));
        final SleepLogic.Night night = SleepLogic.session(now - 600000, now - 120000, true, uses);
        final String id = "jtt-sleep-selftest";
        insert(context, record(night, id), new Done() {
                @Override public void done(String error) {
                    if (error != null) {
                        Log.w(TAG, "Self-test: not written: " + error);
                        return;
                    }
                    final HealthConnectManager hc = context.getSystemService(HealthConnectManager.class);
                    hc.deleteRecords(Collections.singletonList(
                                RecordIdFilter.fromClientRecordId(SleepSessionRecord.class, id)),
                            context.getMainExecutor(),
                            new OutcomeReceiver<Void, HealthConnectException>() {
                                @Override public void onResult(Void result) {
                                    Log.i(TAG, "Self-test: written and removed again");
                                }
                                @Override public void onError(HealthConnectException e) {
                                    Log.w(TAG, "Self-test: written but NOT removed", e);
                                }
                            });
                }
            });
    }
}
