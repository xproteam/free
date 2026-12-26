package com.iptv.oynatici;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Yüklenen listeleri diske kaydeder; uygulama açılışında ağ beklemeden gösterilir. */
public final class CacheStore {

    private static final int MAGIC = 0x49505456; // "IPTV"
    private static final int VERSION = 3; // 2: eklenme zamanı, 3: M3U bölümleri
    private static final int MAX_FIELD = 20_000;

    private CacheStore() {
    }

    private static File file(Context ctx, String key) {
        return new File(ctx.getCacheDir(), "list_" + key + ".bin");
    }

    public static void save(Context ctx, String key, ContentBundle b) {
        File target = file(ctx, key);
        File tmp = new File(target.getPath() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                new GZIPOutputStream(new FileOutputStream(tmp)), 64 * 1024))) {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            out.writeLong(System.currentTimeMillis());
            writeStr(out, b.accountInfo);
            writeStr(out, b.warning);
            writeCats(out, b.liveCategories);
            writeCats(out, b.vodCategories);
            writeCats(out, b.seriesCategories);
            writeItems(out, b.liveItems);
            writeItems(out, b.vodItems);
            writeItems(out, b.seriesItems);
            writeItems(out, b.episodeItems);
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        if (target.exists() && !target.delete()) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(target);
    }

    /** Önbellek yoksa veya bozuksa null döner. */
    public static ContentBundle load(Context ctx, String key) {
        File f = file(ctx, key);
        if (!f.exists()) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                new GZIPInputStream(new FileInputStream(f)), 64 * 1024))) {
            if (in.readInt() != MAGIC) return null;
            int version = in.readInt(); // 1: eski kayıt, güncellemeden sonra da çevrimdışı açılabilsin
            if (version < 1 || version > VERSION) return null;
            ContentBundle b = new ContentBundle();
            b.savedAt = in.readLong();
            b.accountInfo = in.readUTF();
            b.warning = in.readUTF();
            readCats(in, b.liveCategories);
            readCats(in, b.vodCategories);
            readCats(in, b.seriesCategories);
            readItems(in, StreamItem.Kind.LIVE, b.liveItems, version);
            readItems(in, StreamItem.Kind.VOD, b.vodItems, version);
            readItems(in, StreamItem.Kind.SERIES, b.seriesItems, version);
            if (version >= 3) readItems(in, StreamItem.Kind.SERIES, b.episodeItems, version);
            return b;
        } catch (IOException | RuntimeException e) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            return null;
        }
    }

    public static void clear(Context ctx, String key) {
        File f = file(ctx, key);
        if (f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    private static void writeStr(DataOutputStream out, String s) throws IOException {
        if (s == null) s = "";
        if (s.length() > MAX_FIELD) s = s.substring(0, MAX_FIELD);
        out.writeUTF(s);
    }

    private static void writeCats(DataOutputStream out, List<CategoryOption> cats) throws IOException {
        out.writeInt(cats.size());
        for (CategoryOption c : cats) {
            writeStr(out, c.id);
            writeStr(out, c.title);
        }
    }

    private static void readCats(DataInputStream in, List<CategoryOption> out) throws IOException {
        int n = in.readInt();
        for (int i = 0; i < n; i++) {
            out.add(new CategoryOption(in.readUTF(), in.readUTF()));
        }
    }

    private static void writeItems(DataOutputStream out, List<StreamItem> items) throws IOException {
        out.writeInt(items.size());
        for (StreamItem it : items) {
            writeStr(out, it.id);
            writeStr(out, it.name);
            writeStr(out, it.categoryId);
            writeStr(out, it.categoryName);
            writeStr(out, it.icon);
            writeStr(out, it.ext);
            writeStr(out, it.rating);
            writeStr(out, it.directUrl);
            out.writeLong(it.added);
        }
    }

    private static void readItems(DataInputStream in, StreamItem.Kind kind, List<StreamItem> out,
                                  int version) throws IOException {
        int n = in.readInt();
        // Kategori adı/kimliği, uzantı ve puan binlerce öğede tekrar eder: tek örnekte paylaşılır
        // (220 bin öğede onlarca MB bellek tasarrufu).
        Map<String, String> pool = new HashMap<>(1024);
        for (int i = 0; i < n; i++) {
            String id = in.readUTF();
            String name = in.readUTF();
            String catId = share(pool, in.readUTF());
            String catName = share(pool, in.readUTF());
            String icon = in.readUTF();
            String ext = share(pool, in.readUTF());
            String rating = share(pool, in.readUTF());
            String direct = in.readUTF();
            StreamItem item = new StreamItem(kind, id, name, catId, catName, icon, ext, rating, direct);
            if (version >= 2) item.added = in.readLong();
            out.add(item);
        }
    }

    static String share(Map<String, String> pool, String s) {
        if (s.isEmpty()) return "";
        if (s.length() > 64) return s;
        String have = pool.get(s);
        if (have != null) return have;
        pool.put(s, s);
        return s;
    }
}
