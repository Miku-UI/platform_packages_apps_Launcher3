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

package com.android.launcher3;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.launcher3.LauncherSettings.Favorites;
import com.android.launcher3.model.FreeModeStore;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.util.IntSet;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class WorkspaceFreeModeTest {

    private Context mContext;
    private final List<String> mCreatedDbs = new ArrayList<>();

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @After
    public void tearDown() {
        for (String name : mCreatedDbs) {
            mContext.deleteDatabase(name);
            File dbFile = mContext.getDatabasePath(name);
            File tmpFile = new File(dbFile.getParentFile(), dbFile.getName() + ".tmp");
            if (tmpFile.exists()) {
                tmpFile.delete();
            }
        }
    }

    private String trackDb(String name) {
        mCreatedDbs.add(name);
        mContext.deleteDatabase(name);
        return name;
    }

    @Test
    public void storeNamingHelpers_roundTrip() {
        assertEquals("launcher_free.db", FreeModeStore.freeDbName("launcher.db"));
        assertEquals("launcher_free.db", FreeModeStore.freeDbName("launcher_free.db"));
        assertEquals("testdb_free", FreeModeStore.freeDbName("testdb"));
        assertEquals("launcher.db", FreeModeStore.baseDbName("launcher_free.db"));
        assertEquals("launcher.db", FreeModeStore.baseDbName("launcher.db"));
        assertEquals("testdb", FreeModeStore.baseDbName("testdb_free"));
        assertTrue(FreeModeStore.isFreeDb("launcher_free.db"));
        assertFalse(FreeModeStore.isFreeDb("launcher.db"));
        assertEquals("launcher_free.db", FreeModeStore.otherDbName("launcher.db"));
        assertEquals("launcher.db", FreeModeStore.otherDbName("launcher_free.db"));
    }

    @Test
    public void copyStore_isAtomicAndDoesNotOverwriteExisting() throws Exception {
        String srcName = trackDb("free_mode_test_src.db");
        String dstName = trackDb("free_mode_test_src_free.db");
        File srcFile = mContext.getDatabasePath(srcName);
        srcFile.getParentFile().mkdirs();

        try (SQLiteDatabase srcDb = SQLiteDatabase.openOrCreateDatabase(srcFile, null)) {
            Favorites.addTableToDb(srcDb, 0L, false);
            ContentValues cv = new ContentValues();
            cv.put(Favorites._ID, 1);
            cv.put(Favorites.CONTAINER, Favorites.CONTAINER_DESKTOP);
            cv.put(Favorites.ITEM_TYPE, Favorites.ITEM_TYPE_APPWIDGET);
            cv.put(Favorites.APPWIDGET_ID, 42);
            srcDb.insertOrThrow(Favorites.TABLE_NAME, null, cv);

            FreeModeStore.copyStore(mContext, srcDb, dstName);
            File dstFile = mContext.getDatabasePath(dstName);
            assertTrue(dstFile.exists() && dstFile.length() > 0);
            assertFalse(new File(dstFile.getParentFile(), dstFile.getName() + ".tmp").exists());

            // Modify source after first copy and ensure copyStore skips overwriting existing store.
            ContentValues cv2 = new ContentValues();
            cv2.put(Favorites._ID, 2);
            cv2.put(Favorites.CONTAINER, Favorites.CONTAINER_DESKTOP);
            cv2.put(Favorites.ITEM_TYPE, Favorites.ITEM_TYPE_APPWIDGET);
            cv2.put(Favorites.APPWIDGET_ID, 99);
            srcDb.insertOrThrow(Favorites.TABLE_NAME, null, cv2);
            FreeModeStore.copyStore(mContext, srcDb, dstName);
        }

        IntSet ids = FreeModeStore.widgetIdsInStore(mContext, dstName);
        assertNotNull(ids);
        assertEquals(1, ids.size());
        assertTrue(ids.contains(42));
        assertFalse(ids.contains(99));
    }

    @Test
    public void widgetIdsInStore_handlesAbsentAndCorruptFilesFailClosed() throws Exception {
        String missingName = trackDb("free_mode_missing.db");
        IntSet missingIds = FreeModeStore.widgetIdsInStore(mContext, missingName);
        assertNotNull(missingIds);
        assertTrue(missingIds.isEmpty());

        String corruptName = trackDb("free_mode_corrupt.db");
        File corruptFile = mContext.getDatabasePath(corruptName);
        corruptFile.getParentFile().mkdirs();
        try (FileOutputStream fos = new FileOutputStream(corruptFile)) {
            fos.write("not a valid sqlite database".getBytes(StandardCharsets.UTF_8));
        }
        assertNull(FreeModeStore.widgetIdsInStore(mContext, corruptName));
    }

    @Test
    public void clampGridBounds_clampsDesktopAndPreservesFreeFields() {
        String dbName = trackDb("free_mode_clamp.db");
        File dbFile = mContext.getDatabasePath(dbName);
        dbFile.getParentFile().mkdirs();
        try (SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)) {
            Favorites.addTableToDb(db, 0L, false);

            ContentValues desktop = new ContentValues();
            desktop.put(Favorites._ID, 1);
            desktop.put(Favorites.CONTAINER, Favorites.CONTAINER_DESKTOP);
            desktop.put(Favorites.SCREEN, 0);
            desktop.put(Favorites.CELLX, 5);
            desktop.put(Favorites.CELLY, 6);
            desktop.put(Favorites.SPANX, 6);
            desktop.put(Favorites.SPANY, 2);
            desktop.put(Favorites.FREEX, 4321);
            desktop.put(Favorites.FREEY, 8765);
            desktop.put(Favorites.FREE_SCALE, 1.8f);
            desktop.put(Favorites.FREE_ROTATION, -25f);
            db.insertOrThrow(Favorites.TABLE_NAME, null, desktop);

            ContentValues hotseat = new ContentValues();
            hotseat.put(Favorites._ID, 2);
            hotseat.put(Favorites.CONTAINER, Favorites.CONTAINER_HOTSEAT);
            hotseat.put(Favorites.SCREEN, 7);
            hotseat.put(Favorites.CELLX, 7);
            hotseat.put(Favorites.CELLY, 0);
            hotseat.put(Favorites.SPANX, 1);
            hotseat.put(Favorites.SPANY, 1);
            db.insertOrThrow(Favorites.TABLE_NAME, null, hotseat);

            FreeModeStore.clampGridBounds(db, 4, 5);

            try (Cursor c = db.query(Favorites.TABLE_NAME,
                    new String[]{Favorites.CELLX, Favorites.CELLY, Favorites.SPANX, Favorites.SPANY,
                            Favorites.FREEX, Favorites.FREEY, Favorites.FREE_SCALE,
                            Favorites.FREE_ROTATION},
                    Favorites._ID + "=1", null, null, null, null)) {
                assertTrue(c.moveToFirst());
                assertEquals(0, c.getInt(0));
                assertEquals(3, c.getInt(1));
                assertEquals(4, c.getInt(2));
                assertEquals(2, c.getInt(3));
                assertEquals(4321, c.getInt(4));
                assertEquals(8765, c.getInt(5));
                assertEquals(1.8f, c.getFloat(6), 0.001f);
                assertEquals(-25f, c.getFloat(7), 0.001f);
            }

            try (Cursor c = db.query(Favorites.TABLE_NAME,
                    new String[]{Favorites.CELLX},
                    Favorites._ID + "=2", null, null, null, null)) {
                assertTrue(c.moveToFirst());
                assertEquals(7, c.getInt(0));
            }
        }
    }

    @Test
    public void sanitizeScaleAndRotation_handlesBoundsAndInvalidValues() {
        assertEquals(WorkspaceFreeMode.DEFAULT_ICON_SCALE,
                WorkspaceFreeMode.sanitizeScale(Float.NaN), 0.0001f);
        assertEquals(WorkspaceFreeMode.DEFAULT_ICON_SCALE,
                WorkspaceFreeMode.sanitizeScale(Float.POSITIVE_INFINITY), 0.0001f);
        assertEquals(WorkspaceFreeMode.DEFAULT_ICON_SCALE,
                WorkspaceFreeMode.sanitizeScale(0f), 0.0001f);
        assertEquals(WorkspaceFreeMode.DEFAULT_ICON_SCALE,
                WorkspaceFreeMode.sanitizeScale(-2f), 0.0001f);
        assertEquals(WorkspaceFreeMode.MIN_ICON_SCALE,
                WorkspaceFreeMode.sanitizeScale(0.1f), 0.0001f);
        assertEquals(WorkspaceFreeMode.MAX_ICON_SCALE,
                WorkspaceFreeMode.sanitizeScale(10f), 0.0001f);
        assertEquals(1.75f, WorkspaceFreeMode.sanitizeScale(1.75f), 0.0001f);

        assertEquals(0f, WorkspaceFreeMode.sanitizeRotation(Float.NaN), 0.0001f);
        assertEquals(0f, WorkspaceFreeMode.sanitizeRotation(Float.NEGATIVE_INFINITY), 0.0001f);
        assertEquals(180f, WorkspaceFreeMode.sanitizeRotation(180f), 0.0001f);
        assertEquals(180f, WorkspaceFreeMode.sanitizeRotation(-180f), 0.0001f);
        assertEquals(-90f, WorkspaceFreeMode.sanitizeRotation(270f), 0.0001f);
        assertEquals(90f, WorkspaceFreeMode.sanitizeRotation(-270f), 0.0001f);
        assertEquals(0f, WorkspaceFreeMode.sanitizeRotation(360f), 0.0001f);
    }

    @Test
    public void itemInfo_clearFreeTransformResetsAllFields() {
        ItemInfo info = new ItemInfo();
        info.freeX = 1234;
        info.freeY = 5678;
        info.freeScale = 2.2f;
        info.freeRotation = -45f;
        assertTrue(info.hasFreePosition());
        assertTrue(WorkspaceFreeMode.hasIconTransform(info));

        info.clearFreeTransform();
        assertFalse(info.hasFreePosition());
        assertFalse(WorkspaceFreeMode.hasIconTransform(info));
        assertEquals(WorkspaceFreeMode.UNSET, info.freeX);
        assertEquals(WorkspaceFreeMode.UNSET, info.freeY);
        assertEquals(WorkspaceFreeMode.DEFAULT_ICON_SCALE, info.freeScale, 0.0001f);
        assertEquals(WorkspaceFreeMode.DEFAULT_ICON_ROTATION, info.freeRotation, 0.0001f);
    }

    @Test
    public void ensureFreePositionColumns_isIdempotentAndSkipsReadOnlyAndMissing() {
        String dbName = trackDb("free_mode_columns.db");
        File dbFile = mContext.getDatabasePath(dbName);
        dbFile.getParentFile().mkdirs();
        try (SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)) {
            db.execSQL("CREATE TABLE legacy (_id INTEGER PRIMARY KEY, cellX INTEGER)");
            Favorites.ensureFreePositionColumns(db, "nonexistent");
        }

        try (SQLiteDatabase ro = SQLiteDatabase.openDatabase(
                dbFile.getPath(), null, SQLiteDatabase.OPEN_READONLY)) {
            Favorites.ensureFreePositionColumns(ro, "legacy");
            assertFalse(readColumns(ro, "legacy").contains(Favorites.FREEX.toLowerCase(Locale.US)));
        }

        try (SQLiteDatabase rw = SQLiteDatabase.openOrCreateDatabase(dbFile, null)) {
            Favorites.ensureFreePositionColumns(rw, "legacy");
            Favorites.ensureFreePositionColumns(rw, "legacy");
            Set<String> cols = readColumns(rw, "legacy");
            assertTrue(cols.contains(Favorites.FREEX.toLowerCase(Locale.US)));
            assertTrue(cols.contains(Favorites.FREEY.toLowerCase(Locale.US)));
            assertTrue(cols.contains(Favorites.FREE_SCALE.toLowerCase(Locale.US)));
            assertTrue(cols.contains(Favorites.FREE_ROTATION.toLowerCase(Locale.US)));
        }
    }

    private static Set<String> readColumns(SQLiteDatabase db, String table) {
        Set<String> cols = new HashSet<>();
        try (Cursor c = db.rawQuery("PRAGMA table_info(" + table + ")", null)) {
            int idx = c.getColumnIndex("name");
            while (c.moveToNext()) {
                cols.add(c.getString(idx).toLowerCase(Locale.US));
            }
        }
        return cols;
    }
}
