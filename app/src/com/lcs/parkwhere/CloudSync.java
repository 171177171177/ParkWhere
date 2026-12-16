package com.lcs.parkwhere;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 把整份备份（车位 + 行程 + 设置）上传到 Supabase，或从云端恢复。
 *
 * Supabase 免费版自带 Postgres 与 PostgREST，不需要任何 SDK——一条 HttpURLConnection
 * 就能读写。约定一张表：
 *
 *   create table backups (
 *     id text primary key,
 *     data jsonb not null,
 *     updated_at timestamptz default now()
 *   );
 *
 * 单用户场景下用固定行 id "local"。行级安全不设限制时，anon key 也能读写这一行。
 */
public class CloudSync {

    private static final String ROW_ID = "local";
    private static final String TABLE = "backups";

    private static String base(String url) {
        String u = url == null ? "" : url.trim();
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        return u;
    }

    private static void require(String url, String key) throws Exception {
        if (base(url).length() == 0) {
            throw new Exception("请先填写 Supabase URL");
        }
        if (key == null || key.trim().length() == 0) {
            throw new Exception("请先填写 anon key");
        }
    }

    /** 上传。重复上传覆盖同一行。 */
    public static void push(Context ctx, String url, String key) throws Exception {
        require(url, key);
        String json = Backup.exportJson(ctx);
        String endpoint = base(url) + "/rest/v1/" + TABLE;

        HttpURLConnection c = (HttpURLConnection) new URL(endpoint).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setDoOutput(true);
        c.setRequestProperty("apikey", key.trim());
        c.setRequestProperty("Authorization", "Bearer " + key.trim());
        c.setRequestProperty("Content-Type", "application/json");
        // 主键冲突时覆盖而不是报 409
        c.setRequestProperty("Prefer", "resolution=merge-duplicates");

        String body = "{\"id\":\"" + ROW_ID + "\",\"data\":" + json + "}";
        OutputStream os = c.getOutputStream();
        os.write(body.getBytes("UTF-8"));
        os.flush();
        os.close();

        int code = c.getResponseCode();
        c.disconnect();
        if (code < 200 || code >= 300) {
            throw new Exception("上传失败：HTTP " + code);
        }
    }

    /** 从云端取回并合并恢复（与导入备份同一逻辑：只补缺，不删除现有记录）。 */
    public static void pull(Context ctx, String url, String key) throws Exception {
        require(url, key);
        String endpoint = base(url) + "/rest/v1/" + TABLE
                + "?id=eq." + ROW_ID + "&select=data";

        HttpURLConnection c = (HttpURLConnection) new URL(endpoint).openConnection();
        c.setRequestMethod("GET");
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setRequestProperty("apikey", key.trim());
        c.setRequestProperty("Authorization", "Bearer " + key.trim());

        int code = c.getResponseCode();
        if (code != 200) {
            c.disconnect();
            throw new Exception("读取失败：HTTP " + code);
        }
        BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) {
            sb.append(line);
        }
        r.close();
        c.disconnect();

        JSONArray arr = new JSONArray(sb.toString());
        if (arr.length() == 0) {
            throw new Exception("云端还没有备份");
        }
        JSONObject row = arr.getJSONObject(0);
        Backup.importJson(ctx, row.getJSONObject("data").toString());
    }
}
