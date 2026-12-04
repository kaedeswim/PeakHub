package me.hubcore;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * Panel web ligero (servidor HTTP del propio JDK). Protegido por token. Desactivado por defecto.
 * Permite: ver jugadores, editar los .yml y recargar, enviar anuncios.
 */
public class WebPanel {
    private static final List<String> FILES = Arrays.asList("config", "scoreboard", "tab", "selector", "hotbar", "cosmetics", "modes");
    private final HubCore pl;
    private HttpServer server;
    private ExecutorService pool;
    private String token = "";

    public WebPanel(HubCore pl) { this.pl = pl; }

    public boolean running() { return server != null; }
    public int port() { return pl.cfg("config").getInt("web.port", 8123); }

    /** Arranca o detiene el panel segun config.yml (web.enabled). */
    public void sync() {
        boolean want = pl.cfg("config").getBoolean("web.enabled", false);
        if (want && server == null) start();
        else if (!want && server != null) stop();
    }

    private void loadToken() throws IOException {
        File f = new File(pl.getDataFolder(), "web-token.txt");
        if (f.exists()) {
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8));
            try { String l = r.readLine(); token = l == null ? "" : l.trim(); } finally { r.close(); }
        }
        if (token.length() < 16) {
            String chars = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
            SecureRandom rnd = new SecureRandom();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 28; i++) sb.append(chars.charAt(rnd.nextInt(chars.length())));
            token = sb.toString();
            Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
            try { w.write(token); } finally { w.close(); }
        }
    }

    public void start() {
        try {
            loadToken();
            String bind = pl.cfg("config").getString("web.bind", "0.0.0.0");
            server = HttpServer.create(new InetSocketAddress(bind, port()), 0);
            pool = Executors.newFixedThreadPool(2, new ThreadFactory() {
                public Thread newThread(Runnable r) { Thread t = new Thread(r, "PeakHub-Web"); t.setDaemon(true); return t; }
            });
            server.setExecutor(pool);
            server.createContext("/", new HttpHandler() {
                public void handle(HttpExchange ex) throws IOException { route(ex); }
            });
            server.start();
            pl.getLogger().info("Panel web activo en puerto " + port() + " (token en plugins/PeakHub/web-token.txt)");
        } catch (Throwable t) {
            server = null;
            pl.getLogger().warning("No se pudo iniciar el panel web: " + t);
        }
    }

    public void stop() {
        if (server != null) { try { server.stop(0); } catch (Throwable ignored) {} server = null; }
        if (pool != null) { pool.shutdownNow(); pool = null; }
    }

    // ------------------------------------------------------------
    private void send(HttpExchange ex, int code, String body, String type) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(code, b.length);
        OutputStream o = ex.getResponseBody();
        o.write(b);
        o.close();
    }

    private static String esc(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c == '\n') sb.append("\\n");
            else if (c < 0x20) sb.append(' ');
            else sb.append(c);
        }
        return sb.toString();
    }

    private String body(HttpExchange ex) throws IOException {
        InputStream in = ex.getRequestBody();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n, total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > 262144) throw new IOException("cuerpo demasiado grande");
            bo.write(buf, 0, n);
        }
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }

    private String param(HttpExchange ex, String key) {
        String q = ex.getRequestURI().getRawQuery();
        if (q == null) return null;
        for (String kv : q.split("&")) {
            String[] p = kv.split("=", 2);
            if (p[0].equals(key) && p.length > 1) return p[1];
        }
        return null;
    }

    private boolean auth(HttpExchange ex) {
        String t = ex.getRequestHeaders().getFirst("X-Token");
        boolean ok = t != null && MessageDigest.isEqual(t.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8));
        if (!ok) { try { Thread.sleep(400); } catch (InterruptedException ignored) {} }
        return ok;
    }

    private void route(HttpExchange ex) throws IOException {
        try {
            String path = ex.getRequestURI().getPath();
            String method = ex.getRequestMethod();
            if (path.equals("/") || path.equals("/index.html")) {
                InputStream in = pl.getResource("panel.html");
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while (in != null && (n = in.read(buf)) > 0) bo.write(buf, 0, n);
                send(ex, 200, new String(bo.toByteArray(), StandardCharsets.UTF_8), "text/html");
                return;
            }
            if (!auth(ex)) { send(ex, 401, "{\"error\":\"unauthorized\"}", "application/json"); return; }

            if (path.equals("/api/state")) {
                String json = Bukkit.getScheduler().callSyncMethod(pl, new Callable<String>() {
                    public String call() {
                        StringBuilder sb = new StringBuilder("{");
                        sb.append("\"server\":\"").append(esc(ChatStrip.strip(pl.cfg("config").getString("server-name", "Server")))).append("\",");
                        sb.append("\"version\":\"").append(esc(Bukkit.getBukkitVersion())).append("\",");
                        sb.append("\"online\":").append(Bukkit.getOnlinePlayers().size()).append(",\"max\":").append(Bukkit.getMaxPlayers()).append(",");
                        sb.append("\"players\":[");
                        boolean first = true;
                        for (Player p : Bukkit.getOnlinePlayers()) {
                            if (!first) sb.append(',');
                            first = false;
                            sb.append("{\"name\":\"").append(esc(p.getName())).append("\",\"group\":\"").append(esc(Hooks.group(p)))
                              .append("\",\"ping\":").append(Hooks.ping(p)).append(",\"world\":\"").append(esc(p.getWorld().getName())).append("\"}");
                        }
                        sb.append("],\"files\":[");
                        for (int i = 0; i < FILES.size(); i++) { if (i > 0) sb.append(','); sb.append('"').append(FILES.get(i)).append('"'); }
                        return sb.append("]}").toString();
                    }
                }).get(5, TimeUnit.SECONDS);
                send(ex, 200, json, "application/json");
            } else if (path.equals("/api/file")) {
                String name = param(ex, "name");
                if (name == null || !FILES.contains(name)) { send(ex, 400, "{\"error\":\"archivo invalido\"}", "application/json"); return; }
                File f = new File(pl.getDataFolder(), name + ".yml");
                if (method.equals("GET")) {
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    InputStream in = new FileInputStream(f);
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    in.close();
                    send(ex, 200, new String(bo.toByteArray(), StandardCharsets.UTF_8), "text/plain");
                } else {
                    String yaml = body(ex);
                    try { new YamlConfiguration().loadFromString(yaml); }
                    catch (Exception e) { send(ex, 400, "{\"error\":\"YAML invalido: " + esc(String.valueOf(e.getMessage()).split("\n")[0]) + "\"}", "application/json"); return; }
                    File bak = new File(pl.getDataFolder(), name + ".yml.bak");
                    if (bak.exists()) bak.delete();
                    f.renameTo(bak);
                    Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
                    try { w.write(yaml); } finally { w.close(); }
                    send(ex, 200, "{\"ok\":true}", "application/json");
                    Bukkit.getScheduler().runTask(pl, new Runnable() { public void run() { pl.reload(); } });
                }
            } else if (path.equals("/api/broadcast") && method.equals("POST")) {
                final String text = body(ex).replace("\n", " ").trim();
                if (text.isEmpty() || text.length() > 256) { send(ex, 400, "{\"error\":\"mensaje invalido\"}", "application/json"); return; }
                Bukkit.getScheduler().runTask(pl, new Runnable() {
                    public void run() { Bukkit.broadcastMessage(Util.color(pl.cfg("config").getString("messages.prefix", "") + text)); }
                });
                send(ex, 200, "{\"ok\":true}", "application/json");
            } else if (path.equals("/api/reload") && method.equals("POST")) {
                send(ex, 200, "{\"ok\":true}", "application/json");
                Bukkit.getScheduler().runTask(pl, new Runnable() { public void run() { pl.reload(); } });
            } else send(ex, 404, "{\"error\":\"not found\"}", "application/json");
        } catch (Throwable t) {
            try { send(ex, 500, "{\"error\":\"" + esc(String.valueOf(t)) + "\"}", "application/json"); } catch (Throwable ignored) {}
        } finally {
            ex.close();
        }
    }

    /** Quita codigos de color & y § para mostrar en la web. */
    static final class ChatStrip {
        static String strip(String s) { return s == null ? "" : s.replaceAll("(?i)[&\u00a7][0-9A-FK-OR]", ""); }
    }
}
