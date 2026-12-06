package dev.rinha.android.storage;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.runtime.ModuleContext;
import dev.rinha.android.lyrics.LyricsCrypto;
import dev.rinha.android.model.ScanResult;
import dev.rinha.android.model.TrackEntry;
import dev.rinha.android.model.TrackMetadata;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * Strictly read-only scanner for Apple Music downloaded HLS assets,
 * stable_identifier, MediaLibrary.sqlitedb, and local imageAssets artwork.
 */
public final class AppleMusicScanner {
    private static final String PRIVATE_HLS_DIR = "/data/data/com.apple.android.music/no_backup/assets/hls";
    private static final String FALLBACK_HLS_DIR = "/sdcard/Download/hls";
    private static final String PRIVATE_DB_FILE = "/data/data/com.apple.android.music/databases/MediaLibrary.sqlitedb";
    private static final String FALLBACK_DB_FILE = "/sdcard/Download/com.apple.android.music/databases/MediaLibrary.sqlitedb";
    private static final String PRIVATE_IMAGE_DIR = "/data/data/com.apple.android.music/no_backup/imageAssets";
    private static final String FALLBACK_IMAGE_DIR = "/sdcard/Download/com.apple.android.music/no_backup/imageAssets";
    private static final String STABLE_ID_FILE = "/data/data/com.apple.android.music/shared_prefs/ams_stable_identifier_prefs.xml";
    private static final String ACCOUNT_TABLE_FILE = "/data/data/com.apple.android.music/files/AccountTable.json";
    private static final String FALLBACK_ACCOUNT_TABLE_FILE = "/sdcard/Download/com.apple.android.music/files/AccountTable.json";

    private static final Pattern XML_ANDROID_ID = Pattern.compile("android_id[^>]*value=\"([^\"]+)\"");
    private static final Pattern ASSET_ID_PATTERN = Pattern.compile("_A(\\d+)_");
    private static final String METADATA_SQL_WITH_LYRICS =
        "SELECT s.item_pid, i.album_pid, i.item_artist_pid, a.album_artist_pid, "
            + "x.title, i.track_number, x.track_count, i.disc_number, x.disc_count, "
            + "x.year, a.album, ia.item_artist, aa.album_artist, g.genre, "
            + "l.offline_lyrics_location, l.lyrics "
            + "FROM item_store s "
            + "JOIN item_extra x ON x.item_pid = s.item_pid "
            + "JOIN item i ON i.item_pid = s.item_pid "
            + "LEFT JOIN album a ON a.album_pid = i.album_pid "
            + "LEFT JOIN item_artist ia ON ia.item_artist_pid = i.item_artist_pid "
            + "LEFT JOIN album_artist aa ON aa.album_artist_pid = a.album_artist_pid "
            + "LEFT JOIN genre g ON g.genre_id = i.genre_id "
            + "LEFT JOIN lyrics l ON l.item_pid = s.item_pid "
            + "WHERE s.asset_adam_id = ? OR s.store_item_id = ? "
            + "LIMIT 1";
    private static final String METADATA_SQL =
        "SELECT s.item_pid, i.album_pid, i.item_artist_pid, a.album_artist_pid, "
            + "x.title, i.track_number, x.track_count, i.disc_number, x.disc_count, "
            + "x.year, a.album, ia.item_artist, aa.album_artist, g.genre "
            + "FROM item_store s "
            + "JOIN item_extra x ON x.item_pid = s.item_pid "
            + "JOIN item i ON i.item_pid = s.item_pid "
            + "LEFT JOIN album a ON a.album_pid = i.album_pid "
            + "LEFT JOIN item_artist ia ON ia.item_artist_pid = i.item_artist_pid "
            + "LEFT JOIN album_artist aa ON aa.album_artist_pid = a.album_artist_pid "
            + "LEFT JOIN genre g ON g.genre_id = i.genre_id "
            + "WHERE s.asset_adam_id = ? OR s.store_item_id = ? "
            + "LIMIT 1";
    private static final String PLAYLIST_MEMBERSHIP_SQL =
        "SELECT item_pid, container_pid FROM container_item";
    private static final String CLOUD_ACCOUNT_ID_SQL =
        "SELECT value FROM _MLDatabaseProperties WHERE key = 'MLCloudAccountID' LIMIT 1";

    private final ModuleContext runtime;

    public AppleMusicScanner(ModuleContext runtime) {
        this.runtime = runtime;
    }

    public ScanResult scan() {
        File root = resolveHlsRoot();
        String androidId = safeReadAndroidId();
        if (root == null) {
            String message = RinhaStrings.scannerUnavailable(PRIVATE_HLS_DIR);
            runtime.log("HLS directory unavailable: " + PRIVATE_HLS_DIR, null);
            return new ScanResult(null, androidId, 0, 0, new ArrayList<>(), message);
        }

        List<File> allFiles = new ArrayList<>();
        collectFiles(root, allFiles, 0);
        allFiles.sort(Comparator.comparing(File::getPath));

        List<File> mediaFiles = new ArrayList<>();
        List<File> keyFiles = new ArrayList<>();
        for (File file : allFiles) {
            if (isMediaFile(file)) {
                mediaFiles.add(file);
            } else if (isContentKeyFile(file)) {
                keyFiles.add(file);
            }
        }

        File fallbackKey = keyFiles.isEmpty() ? findFallbackKey(allFiles) : keyFiles.get(0);
        DatabaseSnapshot dbSnapshot = openMetadataDatabaseSnapshot();
        SQLiteDatabase database = dbSnapshot != null ? dbSnapshot.database : null;
        String imageDir = root.getAbsolutePath().startsWith("/sdcard/") ? FALLBACK_IMAGE_DIR : PRIVATE_IMAGE_DIR;
        File assetsDir = root.getParentFile();

        List<TrackEntry> tracks = new ArrayList<>();
        int lyricsFound = 0;
        try {
            Map<Long, Set<Long>> playlistsByItem = loadPlaylistMemberships(database);
            for (File media : mediaFiles) {
                File matchedKey = findNearestKey(media, keyFiles);
                if (matchedKey == null) {
                    matchedKey = fallbackKey;
                }
                if (matchedKey != null) {
                    TrackMetadata metadata = queryMetadata(database, media, imageDir, assetsDir, playlistsByItem);
                    if (metadata.hasLocalLyrics()) {
                        lyricsFound++;
                    }
                    tracks.add(new TrackEntry(media, matchedKey, metadata));
                }
            }
        } finally {
            if (dbSnapshot != null) {
                dbSnapshot.close();
            }
        }

        tracks.sort(TRACK_ORDER);

        String summary = RinhaStrings.scannerSummary(
            androidId.isEmpty() ? RinhaStrings.scannerReadFailed() : maskId(androidId),
            root.getAbsolutePath(),
            allFiles.size(),
            mediaFiles.size(),
            tracks.size(),
            lyricsFound
        );

        runtime.log(
            "HLS scan complete: root=" + root.getAbsolutePath()
                + ", files=" + allFiles.size()
                + ", media=" + mediaFiles.size()
                + ", exportable=" + tracks.size()
                + ", lyrics=" + lyricsFound,
            null
        );
        return new ScanResult(root, androidId, allFiles.size(), mediaFiles.size(), tracks, summary);
    }

    /**
     * Reads candidate non-zero Apple Music account DSIDs strictly read-only from
     * {@code AccountTable.json} and {@code MediaLibrary.sqlitedb (_MLDatabaseProperties.MLCloudAccountID)}.
     */
    public List<String> readAccountDsids() {
        Set<String> ordered = new LinkedHashSet<>();
        for (String path : new String[] {ACCOUNT_TABLE_FILE, FALLBACK_ACCOUNT_TABLE_FILE}) {
            File file = new File(path);
            if (file.isFile() && file.canRead()) {
                try {
                    String json = readTextFile(file);
                    ordered.addAll(LyricsCrypto.parseAccountTableDsids(json));
                } catch (Exception error) {
                    runtime.log("Failed reading AccountTable.json from " + path, error);
                }
            }
        }
        if (ordered.isEmpty()) {
            DatabaseSnapshot dbSnapshot = openMetadataDatabaseSnapshot();
            if (dbSnapshot != null) {
                try (Cursor cursor = dbSnapshot.database.rawQuery(CLOUD_ACCOUNT_ID_SQL, null)) {
                    if (cursor.moveToFirst()) {
                        String dsid = stringOrEmpty(cursor, 0).trim();
                        if (!dsid.isEmpty() && !"0".equals(dsid)) {
                            ordered.add(dsid);
                        }
                    }
                } catch (Exception ignored) {
                    // Optional table/property.
                } finally {
                    dbSnapshot.close();
                }
            }
        }
        return new ArrayList<>(ordered);
    }

    public String readAndroidId() throws Exception {
        String xml = readTextFile(new File(STABLE_ID_FILE)).trim();
        if (xml.isEmpty()) {
            throw new IOException("ams_stable_identifier_prefs.xml is empty");
        }
        Matcher matcher = XML_ANDROID_ID.matcher(xml);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }
        Document document = DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(new InputSource(new StringReader(xml)));
        NodeList nodes = document.getElementsByTagName("string");
        for (int i = 0; i < nodes.getLength(); i++) {
            Node nameAttr = nodes.item(i).getAttributes().getNamedItem("name");
            if (nameAttr != null && "stable_identifier".equals(nameAttr.getNodeValue())) {
                return nodes.item(i).getTextContent().trim();
            }
        }
        for (int i = 0; i < nodes.getLength(); i++) {
            String value = nodes.item(i).getTextContent().trim();
            if (!value.isEmpty()) {
                return value;
            }
        }
        String fallback = document.getDocumentElement().getTextContent().trim();
        return fallback.isEmpty() ? xml.replaceAll("<[^>]+>", "").trim() : fallback;
    }

    private String safeReadAndroidId() {
        try {
            return readAndroidId();
        } catch (Exception error) {
            runtime.log("Failed reading stable_identifier", error);
            return "";
        }
    }

    private File resolveHlsRoot() {
        File primary = new File(PRIVATE_HLS_DIR);
        if (primary.isDirectory() && primary.canRead()) {
            return primary;
        }
        File fallback = new File(FALLBACK_HLS_DIR);
        if (fallback.isDirectory() && fallback.canRead()) {
            runtime.log("Using fallback HLS directory: " + fallback.getAbsolutePath(), null);
            return fallback;
        }
        return null;
    }

    private static final class DatabaseSnapshot {
        final SQLiteDatabase database;
        final File snapshotDir;

        DatabaseSnapshot(SQLiteDatabase database, File snapshotDir) {
            this.database = database;
            this.snapshotDir = snapshotDir;
        }

        void close() {
            try {
                database.close();
            } catch (Throwable ignored) {
            }
            deleteDirectoryQuietly(snapshotDir);
        }
    }

    /**
     * Copies {@code MediaLibrary.sqlitedb} (plus WAL sidecar) into an isolated directory under the
     * plugin cache before opening with Android's {@link SQLiteDatabase}.
     *
     * <p>Opening Apple Music's live WAL database directly via Android's {@code libsqlite.so} inside
     * the same process as Apple Music's bundled {@code libmedialibrarycore.so} causes POSIX
     * {@code fcntl} lock release on {@code close()}, which can trigger {@code SQLITE_CORRUPT} in
     * {@code SVMediaLibraryNative.queryItemsFromLibrary}. Snapshot-copying avoids any shared inode.
     */
    private DatabaseSnapshot openMetadataDatabaseSnapshot() {
        String sourcePath = new File(PRIVATE_DB_FILE).isFile() ? PRIVATE_DB_FILE : FALLBACK_DB_FILE;
        File sourceDb = new File(sourcePath);
        if (!sourceDb.isFile() || !sourceDb.canRead()) {
            return null;
        }
        File snapshotDir = new File(
            runtime.getCacheDirectory(),
            "ml-snap-" + System.nanoTime() + "-" + Thread.currentThread().getId()
        );
        if (!snapshotDir.mkdirs() && !snapshotDir.isDirectory()) {
            return null;
        }
        File copiedDb = new File(snapshotDir, "MediaLibrary.sqlitedb");
        try {
            copyFileBytes(sourceDb, copiedDb);
            File sourceWal = new File(sourcePath + "-wal");
            if (sourceWal.isFile() && sourceWal.length() > 0 && sourceWal.canRead()) {
                copyFileBytes(sourceWal, new File(snapshotDir, "MediaLibrary.sqlitedb-wal"));
            }
            // Open READWRITE on the private temporary copy so SQLite can cleanly replay WAL
            // and create a fresh local -shm without touching Apple Music's live files.
            SQLiteDatabase db = SQLiteDatabase.openDatabase(
                copiedDb.getAbsolutePath(),
                null,
                SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.NO_LOCALIZED_COLLATORS
            );
            return new DatabaseSnapshot(db, snapshotDir);
        } catch (Exception error) {
            runtime.log("MediaLibrary.sqlitedb snapshot unreadable, falling back to cache filenames", error);
            deleteDirectoryQuietly(snapshotDir);
            return null;
        }
    }

    private static void copyFileBytes(File src, File dst) throws IOException {
        byte[] buf = new byte[64 * 1024];
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
        }
    }

    private static void deleteDirectoryQuietly(File dir) {
        if (dir == null || !dir.exists()) {
            return;
        }
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                if (child.isDirectory()) {
                    deleteDirectoryQuietly(child);
                } else {
                    child.delete();
                }
            }
        }
        dir.delete();
    }

    private Map<Long, Set<Long>> loadPlaylistMemberships(SQLiteDatabase database) {
        if (database == null) {
            return Collections.emptyMap();
        }
        Map<Long, Set<Long>> map = new HashMap<>();
        try (Cursor cursor = database.rawQuery(PLAYLIST_MEMBERSHIP_SQL, null)) {
            while (cursor.moveToNext()) {
                long itemPid = cursor.getLong(0);
                long containerPid = cursor.getLong(1);
                Set<Long> set = map.get(itemPid);
                if (set == null) {
                    set = new HashSet<>();
                    map.put(itemPid, set);
                }
                set.add(containerPid);
            }
        } catch (Exception ignored) {
            // Optional table; ignore if schema differs.
        }
        return map;
    }

    private TrackMetadata queryMetadata(
        SQLiteDatabase database,
        File media,
        String imageDir,
        File assetsDir,
        Map<Long, Set<Long>> playlistsByItem
    ) {
        List<String> candidateIds = new ArrayList<>();
        File parent = media.getParentFile();
        if (parent != null) {
            candidateIds.add(parent.getName());
        }
        Matcher matcher = ASSET_ID_PATTERN.matcher(media.getName());
        if (matcher.find()) {
            String assetId = matcher.group(1);
            if (!candidateIds.contains(assetId)) {
                candidateIds.add(assetId);
            }
        }

        if (database != null) {
            for (String id : candidateIds) {
                TrackMetadata found = querySingleMetadataRow(database, id, imageDir, assetsDir, candidateIds, playlistsByItem);
                if (found != null) {
                    return found;
                }
            }
        }

        String siblingLyrics = resolveLyricsFilePath("", assetsDir, candidateIds);
        if (!siblingLyrics.isEmpty()) {
            return new TrackMetadata(
                0L, 0L, 0L, 0L,
                "", "", "", "",
                0, 0, 0, 0,
                0, "", "", Collections.emptySet(),
                siblingLyrics, ""
            );
        }
        return TrackMetadata.EMPTY;
    }

    private TrackMetadata querySingleMetadataRow(
        SQLiteDatabase database,
        String id,
        String imageDir,
        File assetsDir,
        List<String> candidateIds,
        Map<Long, Set<Long>> playlistsByItem
    ) {
        try (Cursor cursor = database.rawQuery(METADATA_SQL_WITH_LYRICS, new String[] {id, id})) {
            if (cursor.moveToFirst()) {
                return buildTrackMetadataFromCursor(cursor, true, imageDir, assetsDir, candidateIds, playlistsByItem);
            }
            return null;
        } catch (Exception withLyricsErr) {
            try (Cursor cursor = database.rawQuery(METADATA_SQL, new String[] {id, id})) {
                if (cursor.moveToFirst()) {
                    return buildTrackMetadataFromCursor(cursor, false, imageDir, assetsDir, candidateIds, playlistsByItem);
                }
            } catch (Exception error) {
                runtime.log("Metadata query failed for id=" + id, error);
            }
            return null;
        }
    }

    private TrackMetadata buildTrackMetadataFromCursor(
        Cursor cursor,
        boolean hasLyricsCols,
        String imageDir,
        File assetsDir,
        List<String> candidateIds,
        Map<Long, Set<Long>> playlistsByItem
    ) {
        long itemPid = cursor.getLong(0);
        long albumPid = cursor.getLong(1);
        long itemArtistPid = cursor.getLong(2);
        long albumArtistPid = cursor.getLong(3);
        String coverPath = TrackMetadata.resolveCoverPath(albumPid, albumArtistPid, imageDir);
        Set<Long> playlists = playlistsByItem.get(itemPid);
        String dbLyricsLoc = hasLyricsCols ? stringOrEmpty(cursor, 14) : "";
        String inlineLyrics = hasLyricsCols ? stringOrEmpty(cursor, 15) : "";
        String lyricsPath = resolveLyricsFilePath(dbLyricsLoc, assetsDir, candidateIds);
        return new TrackMetadata(
            itemPid,
            albumPid,
            itemArtistPid,
            albumArtistPid,
            stringOrEmpty(cursor, 4),
            stringOrEmpty(cursor, 10),
            stringOrEmpty(cursor, 11),
            stringOrEmpty(cursor, 12),
            cursor.getInt(5),
            cursor.getInt(6),
            cursor.getInt(7),
            cursor.getInt(8),
            cursor.getInt(9),
            stringOrEmpty(cursor, 13),
            coverPath,
            playlists,
            lyricsPath,
            inlineLyrics
        );
    }

    private static String resolveLyricsFilePath(String dbLocation, File assetsDir, List<String> candidateIds) {
        if (dbLocation != null && !dbLocation.trim().isEmpty()) {
            String trimmed = dbLocation.trim();
            File f = new File(trimmed);
            if (f.isFile() && f.length() > 0) {
                return f.getAbsolutePath();
            }
            if (trimmed.startsWith("/data/user/0/")) {
                File alt = new File("/data/data/" + trimmed.substring("/data/user/0/".length()));
                if (alt.isFile() && alt.length() > 0) {
                    return alt.getAbsolutePath();
                }
            }
        }
        if (assetsDir != null && assetsDir.isDirectory() && candidateIds != null) {
            for (String id : candidateIds) {
                if (id == null || id.isEmpty()) {
                    continue;
                }
                File sibling = new File(assetsDir, id + "_lyrics.txt");
                if (sibling.isFile() && sibling.length() > 0) {
                    return sibling.getAbsolutePath();
                }
            }
        }
        return "";
    }

    private static final Comparator<TrackEntry> TRACK_ORDER = (a, b) -> {
        TrackMetadata ma = a.metadata;
        TrackMetadata mb = b.metadata;
        String artistA = !ma.albumArtist.isEmpty() ? ma.albumArtist : ma.artist;
        String artistB = !mb.albumArtist.isEmpty() ? mb.albumArtist : mb.artist;
        int cmp = artistA.compareToIgnoreCase(artistB);
        if (cmp != 0) {
            return cmp;
        }
        cmp = ma.album.compareToIgnoreCase(mb.album);
        if (cmp != 0) {
            return cmp;
        }
        int discA = ma.discNumber > 0 ? ma.discNumber : 1;
        int discB = mb.discNumber > 0 ? mb.discNumber : 1;
        cmp = Integer.compare(discA, discB);
        if (cmp != 0) {
            return cmp;
        }
        cmp = Integer.compare(ma.trackNumber, mb.trackNumber);
        if (cmp != 0) {
            return cmp;
        }
        return a.shortTitle().compareToIgnoreCase(b.shortTitle());
    };

    private static void collectFiles(File dir, List<File> out, int depth) {
        if (depth > 8) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (File child : children) {
            if (child.isDirectory()) {
                collectFiles(child, out, depth + 1);
            } else if (child.isFile()) {
                out.add(child);
            }
        }
    }

    private static boolean isMediaFile(File file) {
        String name = file.getName().toLowerCase(Locale.ROOT);
        return name.endsWith(".mp4") || name.endsWith(".m4s") || name.endsWith(".cmfv");
    }

    private static boolean isContentKeyFile(File file) {
        String name = file.getName().toLowerCase(Locale.ROOT);
        return name.contains("contentkey") || name.equals("content_key") || name.endsWith(".ck");
    }

    private static File findFallbackKey(List<File> files) {
        for (File file : files) {
            if (file.length() > 0 && file.length() <= 65536 && !isMediaFile(file)) {
                return file;
            }
        }
        return null;
    }

    private static File findNearestKey(File media, List<File> keys) {
        File best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (File key : keys) {
            int distance = pathDistance(media.getParentFile(), key.getParentFile());
            if (distance < bestDistance) {
                best = key;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static int pathDistance(File a, File b) {
        if (a == null || b == null) {
            return 1000;
        }
        String ap = a.getAbsolutePath();
        String bp = b.getAbsolutePath();
        if (ap.equals(bp)) {
            return 0;
        }
        int common = 0;
        int limit = Math.min(ap.length(), bp.length());
        while (common < limit && ap.charAt(common) == bp.charAt(common)) {
            common++;
        }
        return 1 + (ap.length() - common) + (bp.length() - common);
    }

    private static String stringOrEmpty(Cursor cursor, int index) {
        return cursor.isNull(index) ? "" : cursor.getString(index);
    }

    private static String readTextFile(File file) throws IOException {
        int maxLen = (int) Math.min(file.length(), 2L * 1024L * 1024L);
        byte[] bytes = new byte[Math.max(maxLen, 0)];
        int offset = 0;
        try (FileInputStream in = new FileInputStream(file)) {
            while (offset < bytes.length) {
                int count = in.read(bytes, offset, bytes.length - offset);
                if (count < 0) {
                    break;
                }
                offset += count;
            }
        }
        return new String(bytes, 0, offset, StandardCharsets.UTF_8);
    }

    private static String maskId(String id) {
        if (id.length() <= 8) {
            return RinhaStrings.scannerIdLoaded(id.length());
        }
        return id.substring(0, 4) + "…" + id.substring(id.length() - 4);
    }
}
