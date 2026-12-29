/*
 * Copyright (C) 2026 Miku UI
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.launcher3.model;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

import androidx.annotation.Nullable;

import com.android.launcher3.LauncherSettings.Favorites;
import com.android.launcher3.logging.FileLog;
import com.android.launcher3.provider.LauncherDbUtils.SQLiteTransaction;
import com.android.launcher3.util.IntSet;

import java.io.File;

/**
 * Manages the sibling SQLite stores used by free layout ({@code <grid>_free.db}).
 */
public final class FreeModeStore {

    private static final String TAG = "FreeModeStore";

    private FreeModeStore() {}

    public static String freeDbName(String baseDb) {
        if (isFreeDb(baseDb)) {
            return baseDb;
        }
        if (baseDb.endsWith(".db")) {
            return baseDb.substring(0, baseDb.length() - 3) + "_free.db";
        }
        return baseDb + "_free";
    }

    public static String baseDbName(String dbName) {
        if (dbName.endsWith("_free.db")) {
            return dbName.substring(0, dbName.length() - "_free.db".length()) + ".db";
        }
        if (dbName.endsWith("_free")) {
            return dbName.substring(0, dbName.length() - "_free".length());
        }
        return dbName;
    }

    public static boolean isFreeDb(String dbName) {
        return dbName.endsWith("_free.db") || dbName.endsWith("_free");
    }

    public static String otherDbName(String dbName) {
        return isFreeDb(dbName) ? baseDbName(dbName) : freeDbName(dbName);
    }

    public static boolean storeExists(Context context, String dbName) {
        File file = context.getDatabasePath(dbName);
        return file.exists() && file.length() > 0;
    }

    /**
     * Atomically snapshots {@code sourceDb} into {@code destName} via a sibling temp file,
     * skipping if a non-empty store already exists at {@code destName}.
     */
    public static void copyStore(Context context, SQLiteDatabase sourceDb, String destName) {
        File dest = context.getDatabasePath(destName);
        if (dest.exists() && dest.length() > 0) {
            FileLog.d(TAG, "copyStore skipped, already exists: " + destName);
            return;
        }
        File parent = dest.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IllegalStateException("Cannot create databases dir for " + destName);
        }
        File temp = new File(parent, dest.getName() + ".tmp");
        if (temp.exists()) {
            temp.delete();
        }
        boolean renamed = false;
        try {
            String path = temp.getAbsolutePath().replace("'", "''");
            sourceDb.execSQL("VACUUM INTO '" + path + "'");
            if (dest.exists()) {
                context.deleteDatabase(destName);
            }
            if (!temp.renameTo(dest)) {
                throw new IllegalStateException("Failed to rename " + temp + " to " + dest);
            }
            renamed = true;
            FileLog.d(TAG, "Copied launcher store to " + destName);
        } finally {
            if (!renamed && temp.exists()) {
                temp.delete();
            }
        }
    }

    /**
     * Returns all {@link Favorites#APPWIDGET_ID} values present in {@code dbName}, an empty set if
     * the store does not exist, or {@code null} if an existing store could not be read.
     */
    @Nullable
    public static IntSet widgetIdsInStore(Context context, String dbName) {
        if (!storeExists(context, dbName)) {
            return new IntSet();
        }
        IntSet ids = new IntSet();
        File file = context.getDatabasePath(dbName);
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(file.getPath(), null,
                SQLiteDatabase.OPEN_READONLY);
             Cursor c = db.query(Favorites.TABLE_NAME, new String[]{Favorites.APPWIDGET_ID},
                     Favorites.ITEM_TYPE + "=" + Favorites.ITEM_TYPE_APPWIDGET,
                     null, null, null, null)) {
            while (c.moveToNext()) {
                ids.add(c.getInt(0));
            }
            return ids;
        } catch (Exception e) {
            Log.w(TAG, "widgetIdsInStore failed for " + dbName, e);
            return null;
        }
    }

    /**
     * Clamps desktop cell coordinates and spans in {@code db} to fit {@code columns x rows}
     * without disturbing free-layout coordinates, scale, rotation, or overlapping items.
     */
    public static void clampGridBounds(SQLiteDatabase db, int columns, int rows) {
        if (db == null || columns <= 0 || rows <= 0) {
            return;
        }
        try (SQLiteTransaction t = new SQLiteTransaction(db)) {
            db.execSQL(
                    "UPDATE " + Favorites.TABLE_NAME
                            + " SET " + Favorites.SPANX + "=MIN(MAX(COALESCE("
                            + Favorites.SPANX + ",1),1),?),"
                            + Favorites.SPANY + "=MIN(MAX(COALESCE("
                            + Favorites.SPANY + ",1),1),?)"
                            + " WHERE " + Favorites.CONTAINER + "=?",
                    new Object[]{columns, rows, Favorites.CONTAINER_DESKTOP});
            db.execSQL(
                    "UPDATE " + Favorites.TABLE_NAME
                            + " SET " + Favorites.CELLX + "=MIN(MAX(COALESCE("
                            + Favorites.CELLX + ",0),0),MAX(0,?-COALESCE("
                            + Favorites.SPANX + ",1))),"
                            + Favorites.CELLY + "=MIN(MAX(COALESCE("
                            + Favorites.CELLY + ",0),0),MAX(0,?-COALESCE("
                            + Favorites.SPANY + ",1)))"
                            + " WHERE " + Favorites.CONTAINER + "=?",
                    new Object[]{columns, rows, Favorites.CONTAINER_DESKTOP});
            t.commit();
        }
    }
}
