package com.leaf.hyperdragshare.codex;

import android.content.ContentValues;
import android.content.ContentResolver;
import android.net.Uri;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteException;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/** Persistent text and image entries for the in-app stash. */
public final class StashStore implements AutoCloseable {
    // Schema 2 reserves the otherwise unused image text column for this origin only.
    private static final String THUMBNAIL_MARKER = "NODE_THUMBNAIL";
    public static final String KIND_TEXT = "text";
    public static final String KIND_IMAGE = "image";

    private static final String DATABASE_NAME = "stash.db";
    private static final int DATABASE_VERSION = 2;
    private static final String TABLE = "stash_entries";
    private static final String DELETIONS = "stash_pending_deletions";
    private static final long MAX_IMAGE_BYTES = 32L * 1024L * 1024L;
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private final Database database;
    private final File stashDirectory;

    public StashStore(Context context) {
        Context appContext = Objects.requireNonNull(context, "context").getApplicationContext();
        database = new Database(Objects.requireNonNull(appContext, "application context"));
        stashDirectory = new File(appContext.getFilesDir(), "stash");
    }

    public Entry addText(String text) throws IOException {
        return addText(text, UUID.randomUUID().toString());
    }

    private Entry addText(String text, String id) throws IOException {
        Objects.requireNonNull(text, "text");
        long createdAt = System.currentTimeMillis();
        ContentValues values = new ContentValues();
        values.put("id", id);
        values.put("kind", KIND_TEXT);
        values.put("text", text);
        values.putNull("image_file_name");
        values.putNull("mime");
        values.put("created_at", createdAt);
        values.put("batch_id", id);
        values.put("batch_order", 0);
        insert(values);
        return new Entry(id, KIND_TEXT, text, null, null, createdAt, id, 0);
    }

    int importText(String text, String importId) throws IOException {
        try {
            SQLiteDatabase db = database.getWritableDatabase();
            db.beginTransaction();
            try {
                if (getEntry(importId) != null) return 0;
                addText(text, importId);
                db.setTransactionSuccessful();
                return 1;
            } finally {
                db.endTransaction();
            }
        } catch (SQLiteException error) {
            throw databaseFailure("import shared text", error);
        }
    }

    /** Copies the image bytes without closing the caller-owned input stream. */
    public Entry addImage(InputStream source, String mime) throws IOException {
        return addImage(source, mime, false);
    }

    Entry addImage(InputStream source, String mime, boolean nodeThumbnail) throws IOException {
        String id = UUID.randomUUID().toString();
        return addImage(source, mime, id, id, 0, System.currentTimeMillis(), nodeThumbnail);
    }

    private Entry addImage(InputStream source, String mime, String id, String batchId, int batchOrder,
                           long createdAt, boolean nodeThumbnail) throws IOException {
        Objects.requireNonNull(source, "source");
        String storedMime = normalizeImageMime(mime);
        // A retry can reuse the entry ID while a rolled-back import is removing its copies.
        String fileName = UUID.randomUUID().toString();
        File imageFile = imageFile(fileName);
        ensureStashDirectory();

        try (FileOutputStream output = new FileOutputStream(imageFile)) {
            byte[] buffer = new byte[8192];
            int count;
            long totalBytes = 0;
            while ((count = source.read(buffer)) != -1) {
                totalBytes += count;
                if (totalBytes > MAX_IMAGE_BYTES) {
                    throw new IOException("图片大小超过 32 MiB 限制");
                }
                output.write(buffer, 0, count);
            }
            output.getFD().sync();
        } catch (IOException error) {
            removeGeneratedFile(imageFile, error);
            throw error;
        }

        storedMime = imageMimeFromFile(storedMime, imageFile);
        ContentValues values = new ContentValues();
        values.put("id", id);
        values.put("kind", KIND_IMAGE);
        values.put("text", nodeThumbnail ? THUMBNAIL_MARKER : null);
        values.put("image_file_name", fileName);
        values.put("mime", storedMime);
        values.put("created_at", createdAt);
        values.put("batch_id", batchId);
        values.put("batch_order", batchOrder);
        try {
            insert(values);
        } catch (IOException error) {
            removeGeneratedFile(imageFile, error);
            throw error;
        }
        return new Entry(id, KIND_IMAGE, values.getAsString("text"), fileName, storedMime, createdAt, batchId, batchOrder);
    }

    private static final String NEWEST_FIRST = "created_at DESC, rowid DESC";

    record DockSnapshot(int count, List<Entry> recent) {}

    DockSnapshot dockSnapshot() throws IOException {
        // Read count and drag source in the same snapshot without materializing the shelf.
        String query = "SELECT " + String.join(", ", COLUMNS) + ", (SELECT count(*) FROM " + TABLE
                + ") FROM " + TABLE + " ORDER BY " + NEWEST_FIRST + " LIMIT 3";
        try (Cursor cursor = database.getReadableDatabase().rawQuery(query, null)) {
            List<Entry> recent = new ArrayList<>(3);
            int count = 0;
            while (cursor.moveToNext()) {
                count = cursor.getInt(COLUMNS.length);
                recent.add(readEntry(cursor));
            }
            return new DockSnapshot(count, recent);
        } catch (SQLiteException error) {
            throw databaseFailure("read stash capsule", error);
        }
    }

    public List<Entry> listEntries() throws IOException {
        List<Entry> entries = new ArrayList<>();
        cleanupPendingDeletions();
        try (Cursor cursor = database.getReadableDatabase().query(
                TABLE,
                COLUMNS,
                null,
                null,
                null,
                null,
                NEWEST_FIRST)) {
            while (cursor.moveToNext()) {
                entries.add(readEntry(cursor));
            }
        } catch (SQLiteException error) {
            throw databaseFailure("list stash entries", error);
        }
        return entries;
    }

    /** One share batch: a failed image rolls back its rows and removes newly copied files. */
    public int addImages(ContentResolver resolver, List<Uri> uris) throws IOException {
        return addImages(resolver, uris, UUID.randomUUID().toString());
    }

    int addImages(ContentResolver resolver, List<Uri> uris, String importId) throws IOException {
        if (uris.isEmpty()) throw new IOException("分享内容没有图片文件");
        List<Entry> added = new ArrayList<>();
        long createdAt = System.currentTimeMillis();
        try {
            SQLiteDatabase db = database.getWritableDatabase();
            db.beginTransaction();
            try {
                // The first entry's immutable ID identifies the share even after regrouping.
                if (getEntry(importId) != null) return 0;
                String batchId = UUID.randomUUID().toString();
                for (Uri uri : uris) {
                    String mime = resolver.getType(uri);
                    if (mime != null && !mime.toLowerCase(Locale.ROOT).startsWith("image/")) {
                        throw new IOException("分享内容包含非图片文件");
                    }
                    try (InputStream source = resolver.openInputStream(uri)) {
                        if (source == null) throw new IOException("无法读取分享的图片");
                        String id = added.isEmpty() ? importId : UUID.randomUUID().toString();
                        added.add(addImage(source, mime, id, batchId, added.size(), createdAt, false));
                    }
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            return added.size();
        } catch (IOException error) {
            for (Entry entry : added) removeGeneratedFile(imageFile(entry.imageFileName), error);
            throw error;
        } catch (SQLiteException | SecurityException error) {
            IOException failure = new IOException("无法保存本次图片：" + error.getMessage(), error);
            for (Entry entry : added) removeGeneratedFile(imageFile(entry.imageFileName), failure);
            throw failure;
        }
    }

    /** Groups existing entries in the caller's visible order without copying their content. */
    public String groupEntries(List<String> orderedIds) throws IOException {
        if (orderedIds.size() < 2) throw new IllegalArgumentException("分组至少需要两项内容");
        String batchId = UUID.randomUUID().toString();
        try {
            SQLiteDatabase db = database.getWritableDatabase();
            db.beginTransaction();
            try {
                for (int index = 0; index < orderedIds.size(); index++) {
                    String id = orderedIds.get(index);
                    requireUuid(id);
                    ContentValues values = new ContentValues();
                    values.put("batch_id", batchId);
                    values.put("batch_order", index);
                    if (db.update(TABLE, values, "id = ?", new String[]{id}) != 1) {
                        throw new IOException("中转站内容已不存在，请刷新后重试");
                    }
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            return batchId;
        } catch (SQLiteException error) {
            throw databaseFailure("group stash entries", error);
        }
    }

    /** Returns the selected entries to independent cards, preserving their original content. */
    public void ungroupEntries(List<String> ids) throws IOException {
        try {
            SQLiteDatabase db = database.getWritableDatabase();
            db.beginTransaction();
            try {
                for (String id : ids) {
                    requireUuid(id);
                    ContentValues values = new ContentValues();
                    values.put("batch_id", id);
                    values.put("batch_order", 0);
                    if (db.update(TABLE, values, "id = ?", new String[]{id}) != 1) {
                        throw new IOException("中转站内容已不存在，请刷新后重试");
                    }
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        } catch (SQLiteException error) {
            throw databaseFailure("ungroup stash entries", error);
        }
    }

    public Entry getEntry(String id) throws IOException {
        requireUuid(id);
        try (Cursor cursor = database.getReadableDatabase().query(
                TABLE,
                COLUMNS,
                "id = ?",
                new String[]{id},
                null,
                null,
                null,
                "1")) {
            return cursor.moveToFirst() ? readEntry(cursor) : null;
        } catch (SQLiteException error) {
            throw databaseFailure("read stash entry", error);
        }
    }

    public File openImage(String id) throws IOException {
        Entry entry = getEntry(id);
        if (entry == null || !KIND_IMAGE.equals(entry.kind)) {
            throw new FileNotFoundException("Stashed image not found: " + id);
        }
        requireUuid(entry.imageFileName);
        File image = imageFile(entry.imageFileName);
        if (!image.isFile()) {
            throw new FileNotFoundException("Stashed image file is missing: " + id);
        }
        return image;
    }

    public boolean delete(String id) throws IOException {
        requireUuid(id);
        try {
            SQLiteDatabase db = database.getWritableDatabase();
            db.beginTransaction();
            boolean deleted;
            try {
                Entry entry = getEntry(id);
                if (entry == null) return false;
                if (KIND_IMAGE.equals(entry.kind)) {
                    File image = imageFile(entry.imageFileName);
                    if (image.isDirectory()) {
                        throw new IOException("Stash image file could not be deleted",
                                new IOException("Stash image path is a directory"));
                    }
                    ContentValues tombstone = new ContentValues();
                    tombstone.put("file_name", entry.imageFileName);
                    db.insertOrThrow(DELETIONS, null, tombstone);
                }
                deleted = db.delete(TABLE, "id = ?", new String[]{id}) == 1;
                if (deleted) db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            if (deleted) cleanupPendingDeletions();
            return deleted;
        } catch (SQLiteException error) {
            throw databaseFailure("delete stash entry", error);
        }
    }

    private void cleanupPendingDeletions() {
        try {
            SQLiteDatabase db = database.getWritableDatabase();
            try (Cursor pending = db.query(DELETIONS, new String[]{"file_name"},
                    null, null, null, null, null)) {
                while (pending.moveToNext()) {
                    String file = pending.getString(0);
                    try {
                        java.nio.file.Files.deleteIfExists(imageFile(file).toPath());
                        db.delete(DELETIONS, "file_name = ?", new String[]{file});
                    } catch (IOException error) {
                        DragShareLog.w("DragShare/Stash", "Pending image deletion will be retried", error);
                    }
                }
            }
        } catch (SQLiteException error) {
            DragShareLog.w("DragShare/Stash", "Cannot process pending image deletions", error);
        }
    }

    @Override
    public void close() {
        database.close();
    }

    private void insert(ContentValues values) throws IOException {
        try {
            database.getWritableDatabase().insertOrThrow(TABLE, null, values);
        } catch (SQLiteException error) {
            throw databaseFailure("save stash entry", error);
        }
    }

    private void ensureStashDirectory() throws IOException {
        if (!stashDirectory.exists() && !stashDirectory.mkdirs()) {
            throw new IOException("Unable to create the stash image directory");
        }
        if (!stashDirectory.isDirectory()) {
            throw new IOException("Stash image path is not a directory: " + stashDirectory);
        }
    }

    private File imageFile(String fileName) {
        requireUuid(fileName);
        return new File(stashDirectory, fileName);
    }

    private static String normalizeImageMime(String mime) {
        if (mime == null || mime.trim().isEmpty()) {
            return "image/*";
        }
        String normalized = mime.trim();
        if (!normalized.toLowerCase(Locale.ROOT).startsWith("image/")) {
            throw new IllegalArgumentException("Image MIME type must start with image/");
        }
        return normalized;
    }

    private static String imageMimeFromFile(String mime, File file) {
        if (mime != null && !"image/*".equalsIgnoreCase(mime)) return mime;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), options);
        return options.outMimeType != null ? options.outMimeType : "image/*";
    }

    Entry resolveDragImage(Entry entry, File source) throws IOException {
        String mime = imageMimeFromFile(entry.mime, source);
        if (Objects.equals(mime, entry.mime)) return entry;
        ContentValues corrected = new ContentValues();
        corrected.put("mime", mime);
        try {
            database.getWritableDatabase().update(TABLE, corrected, "id = ?", new String[]{entry.id});
        } catch (SQLiteException error) {
            throw databaseFailure("update stash image format", error);
        }
        return new Entry(entry.id, entry.kind, entry.nodeThumbnail ? THUMBNAIL_MARKER : null, entry.imageFileName, mime,
                entry.createdAt, entry.batchId, entry.batchOrder);
    }

    private static void requireUuid(String id) {
        if (id == null || !UUID_PATTERN.matcher(id).matches()) {
            throw new IllegalArgumentException("Stash entry id must be a UUID");
        }
    }

    private static void removeGeneratedFile(File file, IOException cause) {
        if (file.exists() && !file.delete()) {
            cause.addSuppressed(new IOException("Unable to remove incomplete stash image: " + file));
        }
    }

    private static IOException databaseFailure(String operation, SQLiteException cause) {
        return new IOException("Unable to " + operation + " in the stash database", cause);
    }

    private static Entry readEntry(Cursor cursor) {
        return new Entry(
                cursor.getString(0),
                cursor.getString(1),
                cursor.isNull(2) ? null : cursor.getString(2),
                cursor.isNull(3) ? null : cursor.getString(3),
                cursor.isNull(4) ? null : cursor.getString(4),
                cursor.getLong(5), cursor.getString(6), cursor.getInt(7));
    }

    private static final String[] COLUMNS = {
            "id", "kind", "text", "image_file_name", "mime", "created_at", "batch_id", "batch_order"
    };

    public static final class Entry {
        public final String id;
        public final String kind;
        public final String text;
        public final boolean nodeThumbnail;
        public final String imageFileName;
        public final String mime;
        public final long createdAt;
        public final String batchId;
        public final int batchOrder;

        private Entry(
                String id,
                String kind,
                String text,
                String imageFileName,
                String mime,
                long createdAt, String batchId, int batchOrder) {
            this.id = id;
            this.kind = kind;
            this.text = KIND_TEXT.equals(kind) ? text : null;
            this.nodeThumbnail = KIND_IMAGE.equals(kind) && THUMBNAIL_MARKER.equals(text);
            this.imageFileName = imageFileName;
            this.mime = mime;
            this.createdAt = createdAt;
            this.batchId = batchId;
            this.batchOrder = batchOrder;
        }
    }

    private static final class Database extends SQLiteOpenHelper {
        Database(Context context) {
            super(context, DATABASE_NAME, null, DATABASE_VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE " + TABLE + " ("
                    + "id TEXT PRIMARY KEY NOT NULL, "
                    + "kind TEXT NOT NULL CHECK(kind IN ('text', 'image')), "
                    + "text TEXT, "
                    + "image_file_name TEXT, "
                    + "mime TEXT, "
                    + "created_at INTEGER NOT NULL, "
                    + "batch_id TEXT NOT NULL, "
                    + "batch_order INTEGER NOT NULL DEFAULT 0)");
        }

        @Override
        public void onOpen(SQLiteDatabase db) {
            super.onOpen(db);
            db.execSQL("CREATE TABLE IF NOT EXISTS " + DELETIONS + " (file_name TEXT PRIMARY KEY NOT NULL)");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN batch_id TEXT");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN batch_order INTEGER NOT NULL DEFAULT 0");
            db.execSQL("UPDATE " + TABLE + " SET batch_id = id");
        }
    }
}
