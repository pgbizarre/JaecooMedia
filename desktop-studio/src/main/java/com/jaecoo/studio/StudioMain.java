package com.jaecoo.studio;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Jaecoo Studio Desktop Launcher + Local Web Server (Mac & Windows).
 */
public class StudioMain {

    private static final int DEFAULT_PORT = 8787;

    public static void main(String[] args) throws Exception {
        File runtimeDir = new File(System.getProperty("user.home"), ".jaecoo-studio");
        runtimeDir.mkdirs();

        File adb = AdbBridge.resolveBundledAdb(runtimeDir);
        AdbBridge bridge = new AdbBridge(runtimeDir, adb);

        int port = DEFAULT_PORT;
        HttpServer server = startServer(port, runtimeDir, bridge);
        int actualPort = server.getAddress().getPort();
        String studioUrl = "http://127.0.0.1:" + actualPort;

        bridge.log("SYS", "Studio Web Server started at " + studioUrl);
        openBrowser(studioUrl);

        boolean headless = Boolean.getBoolean("java.awt.headless") || GraphicsEnvironment.isHeadless();
        if (!headless) {
            showControlWindow(studioUrl, bridge, server);
        } else {
            System.out.println("Jaecoo Studio running at " + studioUrl);
            Thread.currentThread().join();
        }
    }

    private static HttpServer startServer(int preferredPort, File runtimeDir, AdbBridge bridge) throws IOException {
        HttpServer server;
        try {
            server = HttpServer.create(new InetSocketAddress("0.0.0.0", preferredPort), 0);
        } catch (IOException busy) {
            server = HttpServer.create(new InetSocketAddress("0.0.0.0", 0), 0);
        }
        server.setExecutor(Executors.newCachedThreadPool());

        server.createContext("/", ex -> serveStatic(ex));
        server.createContext("/api/studio/info", ex -> handleStudioInfo(ex, bridge));
        server.createContext("/api/studio/scan", ex -> handleScan(ex, bridge));
        server.createContext("/api/studio/logs", ex -> handleLogs(ex, bridge));
        server.createContext("/api/studio/adb/connect", ex -> handleAdbConnect(ex, bridge));
        server.createContext("/api/studio/adb/telemetry", ex -> handleTelemetry(ex, bridge));
        server.createContext("/api/studio/adb/install-bundled", ex -> handleInstallBundled(ex, runtimeDir, bridge));
        server.createContext("/api/studio/adb/install-upload", ex -> handleInstallUpload(ex, runtimeDir, bridge));
        server.createContext("/api/studio/adb/provision", ex -> handleProvision(ex, bridge));
        server.createContext("/api/studio/adb/shell", ex -> handleShell(ex, bridge));
        server.createContext("/api/studio/apk/download", ex -> handleDownloadApk(ex));
        server.createContext("/api/car", ex -> handleCarHttpProxy(ex, bridge));

        server.start();
        return server;
    }

    private static void serveStatic(HttpExchange ex) throws IOException {
        String rawPath = ex.getRequestURI().getPath();
        String relPath = ("/".equals(rawPath) || rawPath.isEmpty()) ? "/index.html" : rawPath;
        if (relPath.contains("..")) {
            sendBytes(ex, 403, "text/plain", new byte[0]);
            return;
        }
        String resPath = "/studio" + relPath;
        try (InputStream in = StudioMain.class.getResourceAsStream(resPath)) {
            if (in == null) {
                // Fall back to index.html
                try (InputStream idx = StudioMain.class.getResourceAsStream("/studio/index.html")) {
                    if (idx == null) {
                        sendBytes(ex, 404, "text/plain", "Not Found".getBytes(StandardCharsets.UTF_8));
                        return;
                    }
                    sendBytes(ex, 200, "text/html; charset=utf-8", AdbBridge.readAllBytes(idx));
                    return;
                }
            }
            sendBytes(ex, 200, mimeFor(relPath), AdbBridge.readAllBytes(in));
        }
    }

    private static void handleStudioInfo(HttpExchange ex, AdbBridge bridge) throws IOException {
        List<String> localIps = getLocalIps();
        int port = ex.getLocalAddress().getPort();
        String primaryUrl = localIps.isEmpty() ? "http://127.0.0.1:" + port : "http://" + localIps.get(0) + ":" + port;
        File bundledMedia = findBundledApk("JaecooMedia");
        File bundledInstaller = findBundledApk("JaecooInstaller");
        String mediaName = bundledMedia != null ? bundledMedia.getName()
            : (hasResource("/bundled/jaecoo-media.apk") ? "JaecooMedia-v3.7.26.apk" : "");
        String installerName = bundledInstaller != null ? bundledInstaller.getName()
            : (hasResource("/bundled/jaecoo-installer.apk") ? "JaecooInstaller-v1.0.12.apk" : "");

        String json = "{"
            + "\"ok\":true,"
            + "\"os\":\"" + AdbBridge.escapeJson(System.getProperty("os.name", "")) + "\","
            + "\"adbAvailable\":" + bridge.isAdbAvailable() + ","
            + "\"adbPath\":\"" + AdbBridge.escapeJson(bridge.getAdbPath()) + "\","
            + "\"studioUrl\":\"" + AdbBridge.escapeJson(primaryUrl) + "\","
            + "\"bundledMediaName\":\"" + AdbBridge.escapeJson(mediaName) + "\","
            + "\"bundledInstallerName\":\"" + AdbBridge.escapeJson(installerName) + "\""
            + "}";
        sendJson(ex, 200, json);
    }

    private static void handleScan(HttpExchange ex, AdbBridge bridge) throws IOException {
        List<AdbBridge.ScanHit> hits = bridge.scanLocalSubnets();
        StringBuilder arr = new StringBuilder("[");
        for (int i = 0; i < hits.size(); i++) {
            AdbBridge.ScanHit h = hits.get(i);
            if (i > 0) arr.append(',');
            arr.append("{")
                .append("\"ip\":\"").append(AdbBridge.escapeJson(h.ip())).append("\",")
                .append("\"adbOpen\":").append(h.adbOpen()).append(",")
                .append("\"httpOpen\":").append(h.httpOpen()).append(",")
                .append("\"carModel\":\"").append(AdbBridge.escapeJson(h.carModel())).append("\",")
                .append("\"jaecooVersion\":\"").append(AdbBridge.escapeJson(h.jaecooVersion())).append("\"")
                .append("}");
        }
        arr.append(']');
        sendJson(ex, 200, "{\"ok\":true,\"devices\":" + arr + "}");
    }

    private static void handleLogs(HttpExchange ex, AdbBridge bridge) throws IOException {
        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        if ("1".equals(q.get("clear"))) {
            bridge.clearLogs();
        }
        List<String> list = bridge.getLogs();
        StringBuilder arr = new StringBuilder("[");
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) arr.append(',');
            arr.append('"').append(AdbBridge.escapeJson(list.get(i))).append('"');
        }
        arr.append(']');
        sendJson(ex, 200, "{\"ok\":true,\"logs\":" + arr + "}");
    }

    private static void handleAdbConnect(HttpExchange ex, AdbBridge bridge) throws IOException {
        String body = readBodyString(ex);
        String ip = jsonField(body, "ip");
        if (ip.isBlank()) {
            sendJson(ex, 400, "{\"ok\":false,\"error\":\"กรุณาระบุ IP รถก่อน\"}");
            return;
        }
        AdbBridge.CmdResult res = bridge.connectWifiAdb(ip);
        boolean connected = res.ok() && (res.output().contains("connected to") || res.output().contains("already connected"));
        sendJson(ex, 200, "{\"ok\":" + connected + ",\"output\":\"" + AdbBridge.escapeJson(res.output()) + "\"}");
    }

    private static void handleTelemetry(HttpExchange ex, AdbBridge bridge) throws IOException {
        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        String ip = q.getOrDefault("ip", "").trim();
        if (ip.isBlank()) {
            sendJson(ex, 400, "{\"ok\":false,\"error\":\"missing ip\"}");
            return;
        }
        Map<String, String> info = bridge.fetchDeviceTelemetry(ip);
        StringBuilder sb = new StringBuilder("{\"ok\":true");
        for (Map.Entry<String, String> e : info.entrySet()) {
            sb.append(",\"").append(AdbBridge.escapeJson(e.getKey())).append("\":\"")
                .append(AdbBridge.escapeJson(e.getValue())).append('"');
        }
        sb.append('}');
        sendJson(ex, 200, sb.toString());
    }

    private static void handleInstallBundled(HttpExchange ex, File runtimeDir, AdbBridge bridge) throws IOException {
        String body = readBodyString(ex);
        String ip = jsonField(body, "ip");
        String which = jsonField(body, "which");
        if (ip.isBlank()) {
            sendJson(ex, 400, "{\"ok\":false,\"error\":\"กรุณาระบุ IP รถก่อน\"}");
            return;
        }
        boolean wantInstaller = "installer".equalsIgnoreCase(which);
        File apk = findBundledApk(wantInstaller ? "JaecooInstaller" : "JaecooMedia");
        if (apk == null) {
            String resName = wantInstaller ? "/bundled/jaecoo-installer.apk" : "/bundled/jaecoo-media.apk";
            apk = extractBundledApk(resName, new File(runtimeDir, wantInstaller ? "JaecooInstaller.apk" : "JaecooMedia.apk"));
        }
        if (apk == null || !apk.exists()) {
            sendJson(ex, 404, "{\"ok\":false,\"error\":\"ไม่พบไฟล์ APK ที่ฝังไว้ในโปรแกรม\"}");
            return;
        }
        AdbBridge.CmdResult res = bridge.installApk(ip, apk);
        boolean success = res.ok() && res.output().toLowerCase().contains("success");
        sendJson(ex, 200, "{\"ok\":" + success + ",\"output\":\"" + AdbBridge.escapeJson(res.output()) + "\"}");
    }

    private static void handleInstallUpload(HttpExchange ex, File runtimeDir, AdbBridge bridge) throws IOException {
        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        String ip = q.getOrDefault("ip", "").trim();
        if (ip.isBlank()) {
            sendJson(ex, 400, "{\"ok\":false,\"error\":\"กรุณาระบุ IP รถก่อน\"}");
            return;
        }
        byte[] bytes = AdbBridge.readAllBytes(ex.getRequestBody());
        if (bytes.length == 0) {
            sendJson(ex, 400, "{\"ok\":false,\"error\":\"ไม่พบข้อมูลไฟล์ APK ที่อัปโหลด\"}");
            return;
        }
        File tmp = new File(runtimeDir, "upload_" + System.currentTimeMillis() + ".apk");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(bytes);
        }
        try {
            AdbBridge.CmdResult res = bridge.installApk(ip, tmp);
            boolean success = res.ok() && res.output().toLowerCase().contains("success");
            sendJson(ex, 200, "{\"ok\":" + success + ",\"output\":\"" + AdbBridge.escapeJson(res.output()) + "\"}");
        } finally {
            tmp.delete();
        }
    }

    private static void handleProvision(HttpExchange ex, AdbBridge bridge) throws IOException {
        String body = readBodyString(ex);
        String ip = jsonField(body, "ip");
        if (ip.isBlank()) {
            sendJson(ex, 400, "{\"ok\":false,\"error\":\"กรุณาระบุ IP รถก่อน\"}");
            return;
        }
        AdbBridge.CmdResult res = bridge.setupDeviceOwnerAndPermissions(ip);
        boolean success = res.ok() || res.output().contains("Active admin set");
        sendJson(ex, 200, "{\"ok\":" + success + ",\"output\":\"" + AdbBridge.escapeJson(res.output()) + "\"}");
    }

    private static void handleShell(HttpExchange ex, AdbBridge bridge) throws IOException {
        String body = readBodyString(ex);
        String ip = jsonField(body, "ip");
        String cmd = jsonField(body, "cmd");
        if (ip.isBlank() || cmd.isBlank()) {
            sendJson(ex, 400, "{\"ok\":false,\"error\":\"กรุณาระบุ IP และคำสั่ง\"}");
            return;
        }
        AdbBridge.CmdResult res = bridge.runShellCommand(ip, cmd);
        sendJson(ex, 200, "{\"ok\":" + res.ok() + ",\"output\":\"" + AdbBridge.escapeJson(res.output()) + "\"}");
    }

    private static void handleDownloadApk(HttpExchange ex) throws IOException {
        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        String which = q.getOrDefault("which", "installer");
        boolean wantInstaller = "installer".equalsIgnoreCase(which);
        File f = findBundledApk(wantInstaller ? "JaecooInstaller" : "JaecooMedia");
        if (f != null && f.exists()) {
            ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + f.getName() + "\"");
            try (FileInputStream fis = new FileInputStream(f)) {
                sendBytes(ex, 200, "application/vnd.android.package-archive", AdbBridge.readAllBytes(fis));
            }
            return;
        }
        String res = wantInstaller ? "/bundled/jaecoo-installer.apk" : "/bundled/jaecoo-media.apk";
        String outName = wantInstaller ? "JaecooInstaller-v1.0.12.apk" : "JaecooMedia-v3.7.26.apk";
        try (InputStream in = StudioMain.class.getResourceAsStream(res)) {
            if (in == null) {
                sendJson(ex, 404, "{\"ok\":false,\"error\":\"ไม่พบไฟล์ APK\"}");
                return;
            }
            ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + outName + "\"");
            sendBytes(ex, 200, "application/vnd.android.package-archive", AdbBridge.readAllBytes(in));
        }
    }

    private static void handleCarHttpProxy(HttpExchange ex, AdbBridge bridge) throws IOException {
        String fullPath = ex.getRequestURI().getRawPath();
        String query = ex.getRequestURI().getRawQuery();
        String carPath = fullPath.replaceFirst("^/api/car", "");
        if (carPath.isEmpty()) carPath = "/";

        String ip = ex.getRequestHeaders().getFirst("X-Car-Ip");
        if (ip == null || ip.isBlank()) {
            ip = parseQuery(query).getOrDefault("carIp", "");
        }
        if (ip.isBlank()) {
            sendJson(ex, 400, "{\"ok\":false,\"error\":\"กรุณาระบุ IP รถก่อน\"}");
            return;
        }
        String targetQuery = (query != null && !query.isBlank()) ? "?" + query : "";
        String cType = ex.getRequestHeaders().getFirst("Content-Type");
        byte[] body = "POST".equalsIgnoreCase(ex.getRequestMethod())
            ? AdbBridge.readAllBytes(ex.getRequestBody())
            : null;

        AdbBridge.HttpProxyResult res = bridge.proxyToCarHttp(ip, ex.getRequestMethod(), carPath + targetQuery, cType, body);
        sendBytes(ex, res.statusCode(), res.contentType(), res.body());
    }

    private static File findBundledApk(String prefix) {
        List<File> dirs = List.of(
            new File("apk"),
            new File("../apk"),
            new File(System.getProperty("user.dir"), "apk")
        );
        for (File dir : dirs) {
            if (!dir.exists() || !dir.isDirectory()) continue;
            File[] matches = dir.listFiles((d, name) -> name.startsWith(prefix) && name.endsWith(".apk"));
            if (matches != null && matches.length > 0) {
                File latest = matches[0];
                for (File m : matches) {
                    if (m.lastModified() > latest.lastModified()) latest = m;
                }
                return latest;
            }
        }
        return null;
    }

    private static File extractBundledApk(String resourcePath, File target) {
        try (InputStream in = StudioMain.class.getResourceAsStream(resourcePath)) {
            if (in == null) return null;
            target.getParentFile().mkdirs();
            try (FileOutputStream fos = new FileOutputStream(target)) {
                byte[] buf = new byte[65536];
                int r;
                while ((r = in.read(buf)) != -1) {
                    fos.write(buf, 0, r);
                }
            }
            return target;
        } catch (IOException e) {
            return null;
        }
    }

    private static boolean hasResource(String res) {
        try (InputStream in = StudioMain.class.getResourceAsStream(res)) {
            return in != null;
        } catch (IOException e) {
            return false;
        }
    }

    private static void showControlWindow(String studioUrl, AdbBridge bridge, HttpServer server) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Jaecoo Studio");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.setSize(460, 210);
            frame.setLocationRelativeTo(null);

            JPanel root = new JPanel(new BorderLayout(12, 12));
            root.setBackground(new Color(9, 13, 24));
            root.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));

            JLabel title = new JLabel("Jaecoo Studio • Wireless Provisioner");
            title.setForeground(new Color(241, 245, 249));
            title.setFont(new Font("SansSerif", Font.BOLD, 16));

            JLabel sub = new JLabel(
                "<html>Web Studio Active: <b style='color:#22d3ee;'>" + studioUrl + "</b><br>"
                    + "ADB Binary: " + (bridge.isAdbAvailable() ? "Ready" : "Not Found")
                    + " • Keep this window open while connected.</html>"
            );
            sub.setForeground(new Color(148, 163, 184));
            sub.setFont(new Font("SansSerif", Font.PLAIN, 12));

            JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            btnRow.setOpaque(false);

            JButton openBtn = new JButton("Open Studio in Browser");
            openBtn.addActionListener(e -> openBrowser(studioUrl));

            JButton quitBtn = new JButton("Stop & Exit");
            quitBtn.addActionListener(e -> {
                server.stop(0);
                System.exit(0);
            });

            btnRow.add(openBtn);
            btnRow.add(quitBtn);

            root.add(title, BorderLayout.NORTH);
            root.add(sub, BorderLayout.CENTER);
            root.add(btnRow, BorderLayout.SOUTH);

            frame.setContentPane(root);
            frame.setMinimumSize(new Dimension(420, 180));
            frame.setVisible(true);
        });
    }

    private static void openBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
            }
        } catch (Exception ignored) {
        }
    }

    private static List<String> getLocalIps() {
        List<String> list = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    if (addr instanceof Inet4Address v4 && v4.isSiteLocalAddress()) {
                        list.add(v4.getHostAddress());
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> map = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) return map;
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                map.put(
                    URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8),
                    URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8)
                );
            }
        }
        return map;
    }

    private static String readBodyString(HttpExchange ex) throws IOException {
        return new String(AdbBridge.readAllBytes(ex.getRequestBody()), StandardCharsets.UTF_8);
    }

    private static String jsonField(String json, String key) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"").matcher(json);
        if (!m.find()) return "";
        return m.group(1)
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
            .replace("\\n", "\n");
    }

    private static void sendJson(HttpExchange ex, int code, String json) throws IOException {
        sendBytes(ex, code, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    private static void sendBytes(HttpExchange ex, int code, String contentType, byte[] data) throws IOException {
        ex.getResponseHeaders().set("Content-Type", contentType);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.sendResponseHeaders(code, data.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(data);
        }
    }

    private static String mimeFor(String path) {
        if (path.endsWith(".css")) return "text/css; charset=utf-8";
        if (path.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".png")) return "image/png";
        return "text/html; charset=utf-8";
    }
}
