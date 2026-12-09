import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Zero-dependency local development & preview server for Jaecoo Web Portal.
 * Run with JDK 17+:
 *   java web/local-server.java
 */
class LocalServer {
    private static final int PORT = Integer.parseInt(System.getProperty("port", "8787"));
    private static final String ADMIN_TOKEN = System.getenv().getOrDefault("ADMIN_TOKEN", "jaecoo2026");

    private static Path webRoot;
    private static Path projectRoot;
    private static Path storageRoot;
    private static Path defaultDataFile;
    private static Path localDataFile;
    private static final List<Map<String, String>> LOCAL_EVENTS = new CopyOnWriteArrayList<>();

    public static void main(String[] args) throws Exception {
        Path cwd = Paths.get("").toAbsolutePath().normalize();
        if (Files.exists(cwd.resolve("index.html")) && Files.exists(cwd.resolve("data/site-data.json"))) {
            webRoot = cwd;
            projectRoot = cwd.getParent();
        } else if (Files.exists(cwd.resolve("web/index.html"))) {
            webRoot = cwd.resolve("web");
            projectRoot = cwd;
        } else {
            System.err.println("Run this server from project root or web/ directory.");
            System.exit(1);
        }

        storageRoot = webRoot.resolve(".local-storage");
        Files.createDirectories(storageRoot);
        defaultDataFile = webRoot.resolve("data/site-data.json");
        localDataFile = webRoot.resolve("data/site-data.local.json");

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
        server.setExecutor(Executors.newFixedThreadPool(8));

        server.createContext("/api/admin/auth", LocalServer::handleAuth);
        server.createContext("/api/admin/analytics", LocalServer::handleAnalytics);
        server.createContext("/api/track", LocalServer::handleTrack);
        server.createContext("/api/site", LocalServer::handleSite);
        server.createContext("/api/upload-multipart", LocalServer::handleMultipart);
        server.createContext("/api/upload", LocalServer::handleUpload);
        server.createContext("/api/files/", LocalServer::handleFiles);
        server.createContext("/api/download/", LocalServer::handleDownload);
        server.createContext("/", LocalServer::handleStatic);

        server.start();
        System.out.println("====================================================");
        System.out.println("Jaecoo Web Portal Local Server running at:");
        System.out.println("  Download Portal : http://127.0.0.1:" + PORT + "/");
        System.out.println("  How-To Guide    : http://127.0.0.1:" + PORT + "/how-to.html");
        System.out.println("  Admin CMS       : http://127.0.0.1:" + PORT + "/j5-admin-control.html");
        System.out.println("  Admin Password  : " + ADMIN_TOKEN);
        System.out.println("====================================================");
    }

    private static boolean isAuthorized(HttpExchange ex) {
        String auth = ex.getRequestHeaders().getFirst("Authorization");
        if (auth == null || !auth.startsWith("Bearer ")) return false;
        return ADMIN_TOKEN.equals(auth.substring(7).trim());
    }

    private static void handleAuth(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        if (!isAuthorized(ex)) {
            sendJson(ex, 401, "{\"ok\":false,\"error\":\"Unauthorized\"}");
            return;
        }
        sendJson(ex, 200, "{\"ok\":true}");
    }

    private static void handleSite(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod().toUpperCase(Locale.ROOT);
        if ("GET".equals(method)) {
            Path src = Files.exists(localDataFile) ? localDataFile : defaultDataFile;
            byte[] bytes = Files.readAllBytes(src);
            sendBytes(ex, 200, "application/json; charset=utf-8", bytes);
            return;
        }
        if ("PUT".equals(method)) {
            if (!isAuthorized(ex)) {
                sendJson(ex, 401, "{\"error\":\"Unauthorized\"}");
                return;
            }
            byte[] body = ex.getRequestBody().readAllBytes();
            Files.write(localDataFile, body);
            recordLocalEvent(ex, "admin_edit", "site_config", "Admin บันทึกการตั้งค่า", "");
            sendJson(ex, 200, "{\"ok\":true}");
            return;
        }
        sendJson(ex, 405, "{\"error\":\"Method not allowed\"}");
    }

    private static void handleUpload(HttpExchange ex) throws IOException {
        if (!"PUT".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        if (!isAuthorized(ex)) {
            sendJson(ex, 401, "{\"error\":\"Unauthorized\"}");
            return;
        }

        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        String fileName = sanitizeName(q.getOrDefault("filename", "upload.bin"));
        String folder = sanitizeFolder(q.getOrDefault("folder", "installers"));
        String key = folder + "/" + System.currentTimeMillis() + "-" + fileName;

        Path target = storageRoot.resolve(key).normalize();
        if (!target.startsWith(storageRoot)) {
            sendJson(ex, 400, "{\"error\":\"Invalid path\"}");
            return;
        }
        Files.createDirectories(target.getParent());
        long size;
        try (InputStream in = ex.getRequestBody()) {
            size = Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        }

        String resp = String.format(
            Locale.ROOT,
            "{\"ok\":true,\"key\":\"%s\",\"fileName\":\"%s\",\"sizeBytes\":%d,\"url\":\"/api/files/%s\"}",
            escapeJson(key), escapeJson(fileName), size, escapeJson(key)
        );
        sendJson(ex, 200, resp);
    }

    private static void handleMultipart(HttpExchange ex) throws IOException {
        if (!isAuthorized(ex)) {
            sendJson(ex, 401, "{\"error\":\"Unauthorized\"}");
            return;
        }
        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        String action = q.getOrDefault("action", "");
        String method = ex.getRequestMethod().toUpperCase(Locale.ROOT);

        if ("POST".equals(method) && "start".equals(action)) {
            String fileName = sanitizeName(q.getOrDefault("filename", "upload.bin"));
            String folder = sanitizeFolder(q.getOrDefault("folder", "installers"));
            String uploadId = UUID.randomUUID().toString();
            String key = folder + "/" + System.currentTimeMillis() + "-" + fileName;
            Files.createDirectories(storageRoot.resolve(".tmp").resolve(uploadId));
            String resp = String.format(
                "{\"ok\":true,\"key\":\"%s\",\"uploadId\":\"%s\",\"fileName\":\"%s\"}",
                escapeJson(key), escapeJson(uploadId), escapeJson(fileName)
            );
            sendJson(ex, 200, resp);
            return;
        }

        if ("PUT".equals(method) && "part".equals(action)) {
            String uploadId = sanitizeName(q.getOrDefault("uploadId", "none"));
            int partNum = Integer.parseInt(q.getOrDefault("partNumber", "1"));
            Path partPath = storageRoot.resolve(".tmp").resolve(uploadId).resolve(String.format("%06d.part", partNum));
            Files.createDirectories(partPath.getParent());
            try (InputStream in = ex.getRequestBody()) {
                Files.copy(in, partPath, StandardCopyOption.REPLACE_EXISTING);
            }
            sendJson(ex, 200, "{\"partNumber\":" + partNum + ",\"etag\":\"local\"}");
            return;
        }

        if ("POST".equals(method) && "complete".equals(action)) {
            String uploadId = sanitizeName(q.getOrDefault("uploadId", "none"));
            String key = q.getOrDefault("key", "installers/file.bin");
            String fileName = sanitizeName(q.getOrDefault("filename", "file.bin"));

            Path target = storageRoot.resolve(key).normalize();
            if (!target.startsWith(storageRoot)) {
                sendJson(ex, 400, "{\"error\":\"Invalid key\"}");
                return;
            }
            Files.createDirectories(target.getParent());
            Path tmpDir = storageRoot.resolve(".tmp").resolve(uploadId);

            long total = 0;
            try (OutputStream out = Files.newOutputStream(target);
                 var stream = Files.list(tmpDir)) {
                List<Path> parts = stream.sorted().toList();
                for (Path p : parts) {
                    total += Files.copy(p, out);
                    Files.deleteIfExists(p);
                }
            }
            Files.deleteIfExists(tmpDir);

            String resp = String.format(
                Locale.ROOT,
                "{\"ok\":true,\"key\":\"%s\",\"fileName\":\"%s\",\"sizeBytes\":%d,\"url\":\"/api/files/%s\"}",
                escapeJson(key), escapeJson(fileName), total, escapeJson(key)
            );
            sendJson(ex, 200, resp);
            return;
        }

        sendJson(ex, 400, "{\"error\":\"Invalid multipart request\"}");
    }

    private static void handleFiles(HttpExchange ex) throws IOException {
        String rawPath = ex.getRequestURI().getPath();
        String key = rawPath.replaceFirst("^/api/files/", "");
        Path file = storageRoot.resolve(key).normalize();
        if (!file.startsWith(storageRoot) || !Files.isRegularFile(file)) {
            sendText(ex, 404, "File not found");
            return;
        }
        serveFileDownload(ex, file, !key.startsWith("images/"));
    }

    private static void handleTrack(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        String raw = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String type = extractJsonStr(raw, "eventType", "page_view");
        String target = extractJsonStr(raw, "target", "/");
        String label = extractJsonStr(raw, "label", target);
        String version = extractJsonStr(raw, "version", "");
        recordLocalEvent(ex, type, target, label, version);
        sendJson(ex, 200, "{\"ok\":true,\"engine\":\"local\"}");
    }

    private static void recordLocalEvent(HttpExchange ex, String type, String target, String label, String version) {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.of("Asia/Bangkok"));
        String ua = Optional.ofNullable(ex.getRequestHeaders().getFirst("User-Agent")).orElse("").toLowerCase(Locale.ROOT);
        String os = ua.contains("iphone") || ua.contains("ipad") ? "iOS"
            : ua.contains("android") ? "Android"
            : ua.contains("windows") ? "Windows"
            : ua.contains("mac") ? "macOS" : "Other";
        Map<String, String> ev = new LinkedHashMap<>();
        ev.put("id", String.valueOf(System.currentTimeMillis()));
        ev.put("created_at", Instant.now().toString());
        ev.put("day", now.format(DateTimeFormatter.ISO_LOCAL_DATE));
        ev.put("event_type", type);
        ev.put("target", target);
        ev.put("label", label);
        ev.put("version", version);
        ev.put("device_os", os);
        ev.put("country", "TH");
        LOCAL_EVENTS.add(0, ev);
        if (LOCAL_EVENTS.size() > 500) LOCAL_EVENTS.remove(LOCAL_EVENTS.size() - 1);
    }

    private static void handleAnalytics(HttpExchange ex) throws IOException {
        if (!isAuthorized(ex)) {
            sendJson(ex, 401, "{\"error\":\"Unauthorized\"}");
            return;
        }
        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        String mode = q.getOrDefault("mode", "30d");
        String today = ZonedDateTime.now(ZoneId.of("Asia/Bangkok")).format(DateTimeFormatter.ISO_LOCAL_DATE);
        String year = today.substring(0, 4);

        int downloads = 0, views = 0, coffeeViews = 0, coffeeClicks = 0;
        Map<String, Integer> platforms = new LinkedHashMap<>();
        platforms.put("macos", 0); platforms.put("windows", 0);
        platforms.put("android_installer", 0); platforms.put("android_media", 0);
        Map<String, int[]> byDay = new TreeMap<>();

        StringBuilder logsSb = new StringBuilder("[");
        boolean firstLog = true;
        for (Map<String, String> e : LOCAL_EVENTS) {
            String et = e.get("event_type");
            String day = e.get("day");
            int[] arr = byDay.computeIfAbsent(day, k -> new int[3]);
            if ("download".equals(et)) {
                downloads++; arr[0]++;
                platforms.merge(e.get("target"), 1, Integer::sum);
            } else if ("page_view".equals(et)) {
                views++; arr[1]++;
            } else if ("coffee_view".equals(et)) {
                coffeeViews++; arr[2]++;
            } else if ("coffee_click".equals(et)) {
                coffeeClicks++;
            }
            if (!firstLog) logsSb.append(",");
            firstLog = false;
            logsSb.append(String.format(
                "{\"id\":%s,\"created_at\":\"%s\",\"day\":\"%s\",\"event_type\":\"%s\",\"target\":\"%s\",\"label\":\"%s\",\"version\":\"%s\",\"device_os\":\"%s\",\"country\":\"%s\"}",
                e.get("id"), escapeJson(e.get("created_at")), escapeJson(day), escapeJson(et),
                escapeJson(e.get("target")), escapeJson(e.get("label")), escapeJson(e.get("version")),
                escapeJson(e.get("device_os")), escapeJson(e.get("country"))
            ));
        }
        logsSb.append("]");

        StringBuilder tlSb = new StringBuilder("[");
        boolean firstTl = true;
        for (var entry : byDay.entrySet()) {
            if (!firstTl) tlSb.append(",");
            firstTl = false;
            int[] v = entry.getValue();
            tlSb.append(String.format("{\"period\":\"%s\",\"downloads\":%d,\"pageViews\":%d,\"coffee\":%d}",
                entry.getKey(), v[0], v[1], v[2]));
        }
        tlSb.append("]");

        double conv = views > 0 ? Math.round((downloads * 1000.0) / views) / 10.0 : 0.0;
        double cfRate = views > 0 ? Math.round((coffeeViews * 1000.0) / views) / 10.0 : 0.0;

        String json = String.format(Locale.ROOT,
            "{\"engine\":\"local\",\"range\":{\"mode\":\"%s\",\"startDay\":\"%s\",\"endDay\":\"%s\",\"activeGranularity\":\"day\"}," +
            "\"availableYears\":[\"%s\"],\"growth\":{\"downloads\":null,\"pageViews\":null,\"coffeeViews\":null}," +
            "\"summary\":{\"kpi\":{\"downloads\":%d,\"pageViews\":%d,\"coffeeViews\":%d,\"coffeeClicks\":%d,\"adminEdits\":0,\"conversionRate\":%.1f,\"coffeeRate\":%.1f}," +
            "\"platforms\":{\"macos\":%d,\"windows\":%d,\"android_installer\":%d,\"android_media\":%d}," +
            "\"devices\":{},\"coffeeDevices\":{},\"countries\":{\"TH\":%d},\"pages\":{},\"howtoTabs\":{},\"versions\":{},\"timeline\":%s}," +
            "\"logs\":%s}",
            escapeJson(mode), today, today, year, downloads, views, coffeeViews, coffeeClicks, conv, cfRate,
            platforms.get("macos"), platforms.get("windows"), platforms.get("android_installer"), platforms.get("android_media"),
            LOCAL_EVENTS.size(), tlSb, logsSb
        );
        sendJson(ex, 200, json);
    }

    private static String extractJsonStr(String raw, String key, String defVal) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"([^\"]*)\"").matcher(raw);
        return m.find() ? m.group(1) : defVal;
    }

    private static void handleDownload(HttpExchange ex) throws IOException {
        String platform = ex.getRequestURI().getPath().replaceFirst("^/api/download/", "");
        recordLocalEvent(ex, "download", platform, "Download " + platform, "1.0.0");
        Path dataFile = Files.exists(localDataFile) ? localDataFile : defaultDataFile;
        String json = Files.readString(dataFile);

        String activeId = extractActiveId(json, platform);
        String downloadUrl = extractFieldForId(json, activeId, "downloadUrl");
        if (downloadUrl != null && downloadUrl.startsWith("/api/files/")) {
            Path target = storageRoot.resolve(downloadUrl.replaceFirst("^/api/files/", "")).normalize();
            if (Files.isRegularFile(target)) {
                serveFileDownload(ex, target, true);
                return;
            }
        }
        if (downloadUrl != null && downloadUrl.startsWith("http")) {
            ex.getResponseHeaders().set("Location", downloadUrl);
            ex.sendResponseHeaders(302, -1);
            ex.close();
            return;
        }

        // Local workspace fallback so Mac DMG & APKs work immediately during local testing
        Path localAsset = resolveLocalWorkspaceAsset(platform);
        if (localAsset != null && Files.isRegularFile(localAsset)) {
            serveFileDownload(ex, localAsset, true);
            return;
        }
        sendText(ex, 404, "No installer binary found for platform: " + platform);
    }

    private static Path resolveLocalWorkspaceAsset(String platform) throws IOException {
        if ("macos".equals(platform)) {
            Path dmg = projectRoot.resolve("dist/JaecooStudio-1.0.0.dmg");
            if (Files.isRegularFile(dmg)) return dmg;
        } else if ("windows".equals(platform)) {
            Path exe = projectRoot.resolve("dist/JaecooStudio-1.0.0.exe");
            if (Files.isRegularFile(exe)) return exe;
        } else if ("android_installer".equals(platform)) {
            return findLatestMatching(projectRoot.resolve("apk"), "JaecooInstaller-", ".apk");
        } else if ("android_media".equals(platform)) {
            return findLatestMatching(projectRoot.resolve("apk"), "JaecooMedia-", ".apk");
        }
        return null;
    }

    private static Path findLatestMatching(Path dir, String prefix, String suffix) throws IOException {
        if (!Files.isDirectory(dir)) return null;
        try (var s = Files.list(dir)) {
            return s.filter(Files::isRegularFile)
                .filter(p -> {
                    String n = p.getFileName().toString();
                    return n.startsWith(prefix) && n.endsWith(suffix) && !n.startsWith("._");
                })
                .max(Comparator.comparingLong(p -> p.toFile().lastModified()))
                .orElse(null);
        }
    }

    private static String extractActiveId(String json, String platform) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(platform) + "\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        return m.find() ? m.group(1) : "";
    }

    private static String extractFieldForId(String json, String id, String field) {
        if (id == null || id.isEmpty()) return null;
        int idx = json.indexOf("\"id\": \"" + id + "\"");
        if (idx < 0) idx = json.indexOf("\"id\":\"" + id + "\"");
        if (idx < 0) return null;
        int end = json.indexOf("}", idx);
        if (end < 0) return null;
        String slice = json.substring(idx, end);
        Matcher m = Pattern.compile("\"" + field + "\"\\s*:\\s*\"([^\"]+)\"").matcher(slice);
        return m.find() ? m.group(1) : null;
    }

    private static void handleStatic(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        if ("/".equals(path) || path.isEmpty()) path = "/index.html";
        if (!path.contains(".")) path = path + ".html";

        Path target = webRoot.resolve(path.substring(1)).normalize();
        if (!target.startsWith(webRoot) || !Files.isRegularFile(target)) {
            sendText(ex, 404, "Not found: " + path);
            return;
        }
        String mime = guessMime(target.getFileName().toString());
        sendBytes(ex, 200, mime, Files.readAllBytes(target));
    }

    private static void serveFileDownload(HttpExchange ex, Path file, boolean attachment) throws IOException {
        String name = file.getFileName().toString();
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", attachment ? "application/octet-stream" : guessMime(name));
        if (attachment) {
            h.set("Content-Disposition", "attachment; filename=\"" + name + "\"");
        }
        long len = Files.size(file);
        ex.sendResponseHeaders(200, len);
        try (InputStream in = Files.newInputStream(file);
             OutputStream out = ex.getResponseBody()) {
            in.transferTo(out);
        }
    }

    private static String guessMime(String name) {
        String l = name.toLowerCase(Locale.ROOT);
        if (l.endsWith(".html")) return "text/html; charset=utf-8";
        if (l.endsWith(".css")) return "text/css; charset=utf-8";
        if (l.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (l.endsWith(".json")) return "application/json; charset=utf-8";
        if (l.endsWith(".png")) return "image/png";
        if (l.endsWith(".jpg") || l.endsWith(".jpeg")) return "image/jpeg";
        if (l.endsWith(".svg")) return "image/svg+xml";
        if (l.endsWith(".ico")) return "image/x-icon";
        return "application/octet-stream";
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> map = new HashMap<>();
        if (raw == null || raw.isEmpty()) return map;
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                String k = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
                String v = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                map.put(k, v);
            }
        }
        return map;
    }

    private static String sanitizeName(String s) {
        return s.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private static String sanitizeFolder(String s) {
        return s.replaceAll("[^a-zA-Z0-9/_-]", "");
    }

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static void sendJson(HttpExchange ex, int code, String json) throws IOException {
        sendBytes(ex, code, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    private static void sendText(HttpExchange ex, int code, String text) throws IOException {
        sendBytes(ex, code, "text/plain; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
    }

    private static void sendBytes(HttpExchange ex, int code, String contentType, byte[] bytes) throws IOException {
        ex.getResponseHeaders().set("Content-Type", contentType);
        ex.sendResponseHeaders(code, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }
}
