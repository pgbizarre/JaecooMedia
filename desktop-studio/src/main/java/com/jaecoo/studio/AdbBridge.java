package com.jaecoo.studio;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Dual-channel bridge managing Wi-Fi ADB (:5555) and JaecooMedia HTTP API (:8088).
 */
public class AdbBridge {

    public static final int DEFAULT_ADB_PORT = 5555;
    public static final int DEFAULT_HTTP_PORT = 8088;
    public static final int STAGE_UPLOAD = 1;
    public static final int STAGE_INSTALL = 2;

    @FunctionalInterface
    public interface InstallProgressListener {
        void onProgress(int overallPercent, int stage, long sentBytes, long totalBytes, double mbps);
    }

    private final File workDir;
    private final File adbExecutable;
    private final HttpClient httpClient;
    private final ConcurrentLinkedDeque<String> logs = new ConcurrentLinkedDeque<>();

    public AdbBridge(File workDir, File adbExecutable) {
        this.workDir = workDir;
        this.adbExecutable = adbExecutable;
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .build();
        log("SYS", "Jaecoo Studio ready. ADB binary: " + (adbExecutable != null ? adbExecutable.getAbsolutePath() : "not found"));
    }

    public boolean isAdbAvailable() {
        return adbExecutable != null && adbExecutable.exists() && adbExecutable.canExecute();
    }

    public String getAdbPath() {
        return adbExecutable != null ? adbExecutable.getAbsolutePath() : "";
    }

    public List<String> getLogs() {
        return new ArrayList<>(logs);
    }

    public void clearLogs() {
        logs.clear();
    }

    public void log(String channel, String message) {
        String ts = java.time.LocalTime.now().withNano(0).toString();
        String line = "[" + ts + "] [" + channel + "] " + message;
        logs.addLast(line);
        while (logs.size() > 300) {
            logs.pollFirst();
        }
    }

    public record ScanHit(String ip, boolean adbOpen, boolean httpOpen, String carModel, String jaecooVersion) {}

    public List<ScanHit> scanLocalSubnets() {
        Set<String> prefixes = new LinkedHashSet<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    if (addr instanceof Inet4Address v4 && v4.isSiteLocalAddress()) {
                        String host = v4.getHostAddress();
                        int lastDot = host.lastIndexOf('.');
                        if (lastDot > 0) {
                            prefixes.add(host.substring(0, lastDot + 1));
                        }
                    }
                }
            }
        } catch (Exception e) {
            log("NET", "Subnet inspect error: " + e.getMessage());
        }

        if (prefixes.isEmpty()) {
            log("NET", "ไม่พบวง Wi-Fi / LAN ที่เชื่อมต่ออยู่");
            return List.of();
        }

        log("NET", "กำลังสแกนวง IP: " + String.join(", ", prefixes) + "*");
        ExecutorService pool = Executors.newFixedThreadPool(48);
        List<Future<ScanHit>> futures = new ArrayList<>();
        for (String prefix : prefixes) {
            for (int host = 1; host <= 254; host++) {
                final String ip = prefix + host;
                futures.add(pool.submit((Callable<ScanHit>) () -> probeHost(ip)));
            }
        }

        List<ScanHit> hits = new ArrayList<>();
        for (Future<ScanHit> f : futures) {
            try {
                ScanHit hit = f.get(4, TimeUnit.SECONDS);
                if (hit != null && (hit.adbOpen() || hit.httpOpen())) {
                    hits.add(hit);
                }
            } catch (Exception ignored) {
            }
        }
        pool.shutdownNow();
        log("NET", "พบอุปกรณ์ที่เปิดพอร์ต 5555/8088 จำนวน " + hits.size() + " เครื่อง");
        return hits;
    }

    public ScanHit probeHost(String ip) {
        boolean adbOpen = isTcpPortOpen(ip, DEFAULT_ADB_PORT, 320);
        boolean httpOpen = isTcpPortOpen(ip, DEFAULT_HTTP_PORT, 320);
        if (!adbOpen && !httpOpen) return null;

        String version = "";
        if (httpOpen) {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create("http://" + ip + ":" + DEFAULT_HTTP_PORT + "/api/service/status"))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
                HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() == 200 && resp.body().contains("isDirectOwner")) {
                    version = "JaecooMedia Online";
                }
            } catch (Exception ignored) {
            }
        }
        return new ScanHit(ip, adbOpen, httpOpen, adbOpen ? "Android Device" : "", version);
    }

    private boolean isTcpPortOpen(String ip, int port, int timeoutMs) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(ip, port), timeoutMs);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public record CmdResult(int exitCode, String output) {
        public boolean ok() {
            return exitCode == 0;
        }
    }

    public CmdResult runAdb(long timeoutSeconds, String... args) {
        return runAdbInternal(true, timeoutSeconds, args);
    }

    public CmdResult runAdbQuiet(long timeoutSeconds, String... args) {
        return runAdbInternal(false, timeoutSeconds, args);
    }

    private CmdResult runAdbInternal(boolean logOutput, long timeoutSeconds, String... args) {
        if (!isAdbAvailable()) {
            String msg = "ไม่พบโปรแกรม adb ในเครื่อง (" + getAdbPath() + ")";
            log("ADB", msg);
            return new CmdResult(-1, msg);
        }
        List<String> cmd = new ArrayList<>();
        cmd.add(adbExecutable.getAbsolutePath());
        Collections.addAll(cmd, args);
        if (logOutput) {
            log("ADB", "$ adb " + String.join(" ", args));
        }
        try {
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            StringBuilder out = new StringBuilder();
            Thread readerThread = new Thread(() -> {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        synchronized (out) {
                            if (!out.isEmpty()) out.append('\n');
                            out.append(line);
                        }
                    }
                } catch (IOException ignored) {
                }
            }, "adb-reader");
            readerThread.setDaemon(true);
            readerThread.start();

            boolean finished = p.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                p.destroyForcibly();
                try {
                    p.getInputStream().close();
                } catch (IOException ignored) {
                }
                readerThread.interrupt();
                log("ADB", "Timeout after " + timeoutSeconds + "s");
                return new CmdResult(-2, "ADB timeout after " + timeoutSeconds + "s");
            }
            try {
                readerThread.join(1_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            int code = p.exitValue();
            String text;
            synchronized (out) {
                text = out.toString().trim();
            }
            if (logOutput && !text.isEmpty()) {
                log("ADB", text);
            }
            return new CmdResult(code, text);
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            String msg = "ADB error: " + e.getMessage();
            log("ADB", msg);
            return new CmdResult(-1, msg);
        }
    }

    public CmdResult connectWifiAdb(String ip) {
        String target = normalizeTarget(ip);
        return runAdb(8, "connect", target);
    }

    public CmdResult disconnectWifiAdb(String ip) {
        String target = normalizeTarget(ip);
        return runAdb(6, "disconnect", target);
    }

    public String getAdbDeviceState(String target) {
        CmdResult list = runAdb(5, "devices");
        if (!list.ok()) return "offline";
        for (String line : list.output().split("\n")) {
            String t = line.trim();
            if (t.startsWith(target)) {
                String[] parts = t.split("\\s+");
                if (parts.length >= 2) return parts[1].trim();
            }
        }
        return "disconnected";
    }

    public Map<String, String> fetchDeviceTelemetry(String ip) {
        String target = normalizeTarget(ip);
        Map<String, String> info = new LinkedHashMap<>();
        boolean port5555 = isTcpPortOpen(stripPort(ip), DEFAULT_ADB_PORT, 500);
        boolean port8088 = isTcpPortOpen(stripPort(ip), DEFAULT_HTTP_PORT, 500);
        info.put("target", target);
        info.put("adbReachable", String.valueOf(port5555));
        info.put("httpReachable", String.valueOf(port8088));
        info.put("adbState", port5555 ? "port_open" : "closed");

        if (port8088) {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create("http://" + stripPort(ip) + ":" + DEFAULT_HTTP_PORT + "/api/service/status"))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
                HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() == 200 && resp.body().contains("\"isDirectOwner\":true")) {
                    info.put("deviceOwner", "com.jaecoo.media");
                }
            } catch (Exception ignored) {
            }
        }

        if (port5555 && isAdbAvailable()) {
            connectWifiAdb(ip);
            String state = getAdbDeviceState(target);
            info.put("adbState", state);
            if ("device".equals(state)) {
                CmdResult model = runAdbQuiet(5, "-s", target, "shell", "getprop", "ro.product.model");
                CmdResult sdk = runAdbQuiet(5, "-s", target, "shell", "getprop", "ro.build.version.sdk");
                CmdResult pkg = runAdbQuiet(6, "-s", target, "shell", "dumpsys", "package", "com.jaecoo.media");
                CmdResult owners = runAdbQuiet(5, "-s", target, "shell", "dumpsys", "device_policy");

                String mStr = model.ok() ? model.output() : "";
                String sStr = sdk.ok() ? sdk.output() : "";
                String jVer = extractVersionName(pkg.output());
                String dOwner = extractDeviceOwner(owners.output());

                info.put("model", mStr);
                info.put("sdk", sStr);
                info.put("jaecooVersion", jVer);
                if (!dOwner.isBlank()) {
                    info.put("deviceOwner", dOwner);
                }
                log("ADB", "Telemetry: model=" + (mStr.isBlank() ? "-" : mStr)
                    + " • sdk=" + (sStr.isBlank() ? "-" : sStr)
                    + " • JaecooMedia=" + (jVer.isBlank() ? "not installed" : jVer)
                    + " • Owner=" + (dOwner.isBlank() ? info.getOrDefault("deviceOwner", "None") : dOwner));
            } else {
                log("ADB", "ADB port 5555 open, state=" + state + " (skipping shell query)");
            }
        }
        return info;
    }

    public CmdResult installApk(String ip, File apkFile) {
        return installApk(ip, apkFile, null);
    }

    /**
     * Pushes the APK to /data/local/tmp and installs it via pm install -r -g while
     * reporting live upload bytes (0-85%) and install stage progress (85-100%).
     */
    public CmdResult installApk(String ip, File apkFile, InstallProgressListener listener) {
        if (!isAdbAvailable()) {
            String msg = "ไม่พบโปรแกรม adb ในเครื่อง (" + getAdbPath() + ")";
            log("ADB", msg);
            return new CmdResult(-1, msg);
        }
        if (apkFile == null || !apkFile.isFile()) {
            String msg = "ไม่พบไฟล์ APK: " + (apkFile == null ? "null" : apkFile.getAbsolutePath());
            log("ADB", msg);
            return new CmdResult(-1, msg);
        }

        String target = normalizeTarget(ip);
        connectWifiAdb(ip);

        long totalBytes = Math.max(1L, apkFile.length());
        String remoteTmp = "/data/local/tmp/jaecoo_studio_install.apk";
        runAdbQuiet(8, "-s", target, "shell", "rm", "-f", remoteTmp);

        if (listener != null) {
            listener.onProgress(0, STAGE_UPLOAD, 0L, totalBytes, 0.0);
        }

        try {
            UploadMonitorResult pushRes = pushApkWithProgress(target, apkFile, remoteTmp, totalBytes, listener);
            if (!pushRes.result.ok()) {
                return pushRes.result;
            }

            if (listener != null) {
                listener.onProgress(85, STAGE_INSTALL, totalBytes, totalBytes, pushRes.lastMbps);
            }

            CmdResult installRes = runPmInstallWithTicker(target, remoteTmp, totalBytes, pushRes.lastMbps, listener);
            boolean installOk = installRes.ok() && installRes.output().toLowerCase(Locale.ROOT).contains("success");
            if (installOk && listener != null) {
                listener.onProgress(100, STAGE_INSTALL, totalBytes, totalBytes, pushRes.lastMbps);
            }
            if (!installOk && installRes.exitCode() == 0) {
                return new CmdResult(-3, installRes.output());
            }
            return installRes;
        } finally {
            runAdbQuiet(8, "-s", target, "shell", "rm", "-f", remoteTmp);
        }
    }

    private record UploadMonitorResult(CmdResult result, double lastMbps) {}

    private UploadMonitorResult pushApkWithProgress(
        String target,
        File apkFile,
        String remoteTmp,
        long totalBytes,
        InstallProgressListener listener
    ) {
        List<String> cmd = List.of(
            adbExecutable.getAbsolutePath(),
            "-s", target,
            "push", apkFile.getAbsolutePath(), remoteTmp
        );
        log("ADB", "$ adb -s " + target + " push " + apkFile.getAbsolutePath() + " " + remoteTmp);

        long pushTimeoutMs = Math.max(240_000L, Math.min(600_000L, (totalBytes / (256L * 1024L) + 90L) * 1000L));
        long startNs = System.nanoTime();
        StringBuilder out = new StringBuilder();
        AtomicLong stdoutBytes = new AtomicLong(0L);

        try {
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectErrorStream(true);
            Process p = pb.start();

            Thread reader = new Thread(() -> readPushOutput(p, out, totalBytes, stdoutBytes), "adb-push-reader");
            reader.setDaemon(true);
            reader.start();

            long maxSent = 0L;
            int lastPct = -1;
            double lastMbps = 0.0;
            String statCmd = "stat -c %s " + remoteTmp + " 2>/dev/null";

            while (p.isAlive()) {
                long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
                if (elapsedMs > pushTimeoutMs) {
                    p.destroyForcibly();
                    reader.interrupt();
                    String msg = "ADB push timeout after " + (pushTimeoutMs / 1000L) + "s";
                    log("ADB", msg);
                    return new UploadMonitorResult(new CmdResult(-2, msg), lastMbps);
                }

                long polled = parsePositiveLong(runAdbQuiet(4, "-s", target, "shell", statCmd).output());
                long observed = Math.max(polled, stdoutBytes.get());
                maxSent = Math.min(totalBytes, Math.max(maxSent, observed));

                int pct = (int) Math.min(85, Math.round((maxSent * 85.0) / totalBytes));
                double sec = Math.max(0.25, (System.nanoTime() - startNs) / 1_000_000_000.0);
                lastMbps = maxSent > 0 ? (maxSent / (1024.0 * 1024.0)) / sec : 0.0;

                if (listener != null && (pct != lastPct || maxSent > 0)) {
                    lastPct = pct;
                    listener.onProgress(pct, STAGE_UPLOAD, maxSent, totalBytes, lastMbps);
                }

                try {
                    Thread.sleep(450);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    p.destroyForcibly();
                    return new UploadMonitorResult(new CmdResult(-1, "ถูกยกเลิก"), lastMbps);
                }
            }

            try {
                reader.join(1_000);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }

            int exit = p.exitValue();
            String text;
            synchronized (out) {
                text = out.toString().trim();
            }
            if (!text.isEmpty()) {
                log("ADB", text);
            }
            double totalSec = Math.max(0.25, (System.nanoTime() - startNs) / 1_000_000_000.0);
            double finalMbps = (totalBytes / (1024.0 * 1024.0)) / totalSec;
            return new UploadMonitorResult(new CmdResult(exit, text), finalMbps);
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            String msg = "ADB push error: " + e.getMessage();
            log("ADB", msg);
            return new UploadMonitorResult(new CmdResult(-1, msg), 0.0);
        }
    }

    private CmdResult runPmInstallWithTicker(
        String target,
        String remoteTmp,
        long totalBytes,
        double uploadMbps,
        InstallProgressListener listener
    ) {
        final CmdResult[] holder = {null};
        Thread installThread = new Thread(
            () -> holder[0] = runAdb(180, "-s", target, "shell", "pm", "install", "-r", "-g", remoteTmp),
            "adb-pm-install"
        );
        installThread.setDaemon(true);
        installThread.start();

        int pct = 86;
        while (installThread.isAlive()) {
            if (listener != null) {
                listener.onProgress(pct, STAGE_INSTALL, totalBytes, totalBytes, uploadMbps);
            }
            if (pct < 98) {
                pct++;
            }
            try {
                installThread.join(1_200);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return holder[0] != null ? holder[0] : new CmdResult(-1, "Installation interrupted");
    }

    private static void readPushOutput(Process p, StringBuilder out, long totalBytes, AtomicLong stdoutBytes) {
        try (InputStream is = p.getInputStream()) {
            byte[] buf = new byte[512];
            StringBuilder token = new StringBuilder();
            int r;
            while ((r = is.read(buf)) != -1) {
                String chunk = new String(buf, 0, r, StandardCharsets.UTF_8);
                synchronized (out) {
                    out.append(chunk);
                }
                for (int i = 0; i < chunk.length(); i++) {
                    char c = chunk.charAt(i);
                    if (c == '\r' || c == '\n') {
                        updateStdoutPercent(token.toString(), totalBytes, stdoutBytes);
                        token.setLength(0);
                    } else {
                        token.append(c);
                    }
                }
                updateStdoutPercent(token.toString(), totalBytes, stdoutBytes);
            }
        } catch (IOException ignored) {
        }
    }

    private static void updateStdoutPercent(String line, long totalBytes, AtomicLong stdoutBytes) {
        int pctIdx = line.indexOf('%');
        if (pctIdx <= 0) return;
        int start = pctIdx - 1;
        while (start >= 0 && Character.isDigit(line.charAt(start))) {
            start--;
        }
        String digits = line.substring(start + 1, pctIdx).trim();
        if (digits.isEmpty()) return;
        try {
            int p = Math.max(0, Math.min(100, Integer.parseInt(digits)));
            long est = (totalBytes * p) / 100L;
            stdoutBytes.accumulateAndGet(est, Math::max);
        } catch (NumberFormatException ignored) {
        }
    }

    private static long parsePositiveLong(String raw) {
        if (raw == null) return 0L;
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (Character.isDigit(c)) {
                digits.append(c);
            } else if (!digits.isEmpty()) {
                break;
            }
        }
        if (digits.isEmpty()) return 0L;
        try {
            return Long.parseLong(digits.toString());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    public CmdResult setupDeviceOwnerAndPermissions(String ip) {
        String target = normalizeTarget(ip);
        connectWifiAdb(ip);
        StringBuilder sb = new StringBuilder();
        CmdResult owner = runAdb(20, "-s", target, "shell", "dpm", "set-device-owner",
            "com.jaecoo.media/.dhizuku.JaecooDeviceAdminReceiver");
        sb.append("[Device Owner] ").append(owner.output()).append('\n');

        CmdResult overlay = runAdb(10, "-s", target, "shell", "appops", "set",
            "com.jaecoo.media", "SYSTEM_ALERT_WINDOW", "allow");
        sb.append("[Overlay Permission] exit=").append(overlay.exitCode()).append('\n');

        CmdResult usage = runAdb(10, "-s", target, "shell", "appops", "set",
            "com.jaecoo.media", "GET_USAGE_STATS", "allow");
        sb.append("[Usage Stats] exit=").append(usage.exitCode()).append('\n');

        CmdResult battery = runAdb(10, "-s", target, "shell", "dumpsys", "deviceidle", "whitelist", "+com.jaecoo.media");
        sb.append("[Battery Whitelist] ").append(battery.output());

        return new CmdResult(owner.ok() ? 0 : owner.exitCode(), sb.toString().trim());
    }

    public CmdResult runShellCommand(String ip, String shellCmd) {
        String target = normalizeTarget(ip);
        connectWifiAdb(ip);
        return runAdb(30, "-s", target, "shell", shellCmd);
    }

    public CmdResult uninstallPackage(String ip, String packageName) {
        String target = normalizeTarget(ip);
        connectWifiAdb(ip);
        return runAdb(60, "-s", target, "uninstall", packageName);
    }

    public List<String> listPackagesByFlag(String ip, String flag) {
        String target = normalizeTarget(ip);
        connectWifiAdb(ip);
        CmdResult res = runAdbQuiet(20, "-s", target, "shell", "pm", "list", "packages", flag);
        if (!res.ok()) {
            log("ADB", "pm list packages " + flag + " failed: " + res.output());
            return List.of();
        }
        List<String> list = new ArrayList<>();
        for (String line : res.output().split("\n")) {
            String t = line.trim();
            if (t.startsWith("package:")) {
                String pkg = t.substring("package:".length()).trim();
                if (!pkg.isEmpty()) list.add(pkg);
            }
        }
        log("ADB", "pm list packages " + flag + " -> " + list.size() + " packages");
        return list;
    }

    public boolean isUserDataPackagePath(String ip, String packageName) {
        String target = normalizeTarget(ip);
        CmdResult res = runAdbQuiet(10, "-s", target, "shell", "pm", "path", packageName);
        if (!res.ok() || res.output().isBlank()) return false;
        boolean hasDataApp = false;
        for (String line : res.output().split("\n")) {
            String p = line.trim();
            if (p.startsWith("package:")) {
                String path = p.substring("package:".length()).trim();
                if (path.startsWith("/system/") || path.startsWith("/vendor/") ||
                    path.startsWith("/product/") || path.startsWith("/system_ext/") ||
                    path.startsWith("/oem/") || path.startsWith("/odm/")) {
                    return false;
                }
                if (path.startsWith("/data/app")) {
                    hasDataApp = true;
                }
            }
        }
        return hasDataApp;
    }

    public static boolean isReservedCarOrSystemPackage(String pkg) {
        if (pkg == null || pkg.isBlank()) return true;
        return "android".equals(pkg)
            || pkg.equals("com.android.car")
            || pkg.startsWith("com.android.car.")
            || pkg.startsWith("com.android.systemui")
            || pkg.startsWith("com.android.settings")
            || pkg.startsWith("com.android.providers.")
            || pkg.startsWith("com.android.packageinstaller")
            || pkg.startsWith("com.google.android.packageinstaller")
            || pkg.startsWith("com.android.permissioncontroller")
            || pkg.startsWith("com.android.shell")
            || pkg.startsWith("com.android.vending")
            || pkg.startsWith("com.google.android.gms")
            || pkg.startsWith("com.google.android.gsf")
            || pkg.startsWith("com.chery.")
            || pkg.startsWith("com.jaecoo.car")
            || pkg.startsWith("com.omoda.")
            || pkg.startsWith("com.desay")
            || pkg.startsWith("com.flyaudio");
    }

    public CmdResult enablePackage(String ip, String packageName) {
        return runShellCommand(ip, "pm enable " + packageName);
    }

    public void exportLogsToFile(File outFile, Map<String, String> metadata) throws IOException {
        File parent = outFile.getParentFile();
        if (parent != null) parent.mkdirs();
        StringBuilder sb = new StringBuilder();
        sb.append("=== JAECOO STUDIO EXECUTION TELEMETRY LOG ===\n");
        sb.append("ExportedAt: ").append(java.time.LocalDateTime.now().withNano(0)).append('\n');
        if (metadata != null) {
            for (Map.Entry<String, String> e : metadata.entrySet()) {
                sb.append(e.getKey()).append(": ").append(e.getValue()).append('\n');
            }
        }
        sb.append("=============================================\n\n");
        for (String line : getLogs()) {
            sb.append(line).append('\n');
        }
        Files.writeString(outFile.toPath(), sb.toString(), StandardCharsets.UTF_8);
        log("SYS", "Exported telemetry log to " + outFile.getAbsolutePath());
    }

    public record HttpProxyResult(int statusCode, String contentType, byte[] body) {}

    public HttpProxyResult proxyToCarHttp(String ip, String method, String pathAndQuery, String contentType, byte[] bodyBytes) {
        String cleanIp = stripPort(ip);
        String url = "http://" + cleanIp + ":" + DEFAULT_HTTP_PORT + pathAndQuery;
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMinutes(15));
            if (contentType != null && !contentType.isBlank()) {
                builder.header("Content-Type", contentType);
            }
            if ("POST".equalsIgnoreCase(method)) {
                builder.POST(HttpRequest.BodyPublishers.ofByteArray(bodyBytes != null ? bodyBytes : new byte[0]));
            } else {
                builder.GET();
            }
            HttpResponse<byte[]> resp = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
            String respType = resp.headers().firstValue("Content-Type").orElse("application/json; charset=utf-8");
            return new HttpProxyResult(resp.statusCode(), respType, resp.body());
        } catch (Exception e) {
            log("HTTP", "Proxy error (" + url + "): " + e.getMessage());
            String json = "{\"ok\":false,\"error\":\"" + escapeJson(e.getMessage()) + "\"}";
            return new HttpProxyResult(502, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
        }
    }

    public interface TransferProgressListener {
        void onProgress(int percent, long transferredBytes, long totalBytes, double speedMbPerSec);
    }

    public File resolveBundledApkFile(String which) {
        boolean wantInstaller = "installer".equalsIgnoreCase(which);
        String prefix = wantInstaller ? "JaecooInstaller" : "JaecooMedia";
        for (File dir : List.of(new File("apk"), new File("../apk"), new File(System.getProperty("user.dir"), "apk"))) {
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
        String resName = wantInstaller ? "/bundled/jaecoo-installer.apk" : "/bundled/jaecoo-media.apk";
        String outName = wantInstaller ? "JaecooInstaller-v1.0.12.apk" : "JaecooMedia-bundled.apk";
        return extractResourceIfPresent(resName, new File(workDir, outName));
    }

    public HttpProxyResult uploadBackupZipStreaming(
        String ip,
        File zipFile,
        AtomicBoolean cancelled,
        TransferProgressListener listener
    ) {
        String cleanIp = stripPort(ip);
        String urlStr = "http://" + cleanIp + ":" + DEFAULT_HTTP_PORT + "/api/service/restore/upload";
        HttpURLConnection conn = null;
        try {
            long total = zipFile.length();
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(180_000);
            conn.setRequestProperty("Content-Type", "application/octet-stream");
            conn.setFixedLengthStreamingMode(total);

            long startedNs = System.nanoTime();
            byte[] buf = new byte[65_536];
            long sent = 0L;
            int lastPct = -1;

            try (FileInputStream fis = new FileInputStream(zipFile);
                 OutputStream os = conn.getOutputStream()) {
                int r;
                while ((r = fis.read(buf)) != -1) {
                    if (cancelled != null && cancelled.get()) {
                        conn.disconnect();
                        return new HttpProxyResult(499, "application/json", "{\"ok\":false,\"error\":\"ยกเลิกการอัปโหลดแล้ว\"}".getBytes(StandardCharsets.UTF_8));
                    }
                    os.write(buf, 0, r);
                    sent += r;
                    int pct = total > 0 ? (int) Math.min(100, (sent * 100L) / total) : 0;
                    if (pct != lastPct || sent == total) {
                        lastPct = pct;
                        double sec = Math.max(0.15, (System.nanoTime() - startedNs) / 1_000_000_000.0);
                        double mbps = (sent / (1024.0 * 1024.0)) / sec;
                        if (listener != null) listener.onProgress(pct, sent, total, mbps);
                    }
                }
                os.flush();
            }

            int code = conn.getResponseCode();
            InputStream respStream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            byte[] respBytes = respStream != null ? readAllBytes(respStream) : new byte[0];
            return new HttpProxyResult(code, "application/json; charset=utf-8", respBytes);
        } catch (Exception e) {
            if (cancelled != null && cancelled.get()) {
                return new HttpProxyResult(499, "application/json", "{\"ok\":false,\"error\":\"ยกเลิกการอัปโหลดแล้ว\"}".getBytes(StandardCharsets.UTF_8));
            }
            log("HTTP", "Upload error: " + e.getMessage());
            String json = "{\"ok\":false,\"error\":\"" + escapeJson(e.getMessage()) + "\"}";
            return new HttpProxyResult(502, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public File downloadLatestBackupTo(
        String ip,
        File destDir,
        TransferProgressListener listener
    ) throws IOException {
        String cleanIp = stripPort(ip);
        String urlStr = "http://" + cleanIp + ":" + DEFAULT_HTTP_PORT + "/api/service/backup/download";
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(120_000);
        int code = conn.getResponseCode();
        if (code != 200) {
            conn.disconnect();
            throw new IOException("HTTP " + code + ": ยังไม่มีไฟล์สำรองบนรถ");
        }
        String disp = conn.getHeaderField("Content-Disposition");
        String fileName = "JaecooMedia-Backup.zip";
        if (disp != null && disp.contains("filename=\"")) {
            int start = disp.indexOf("filename=\"") + 10;
            int end = disp.indexOf('"', start);
            if (end > start) fileName = disp.substring(start, end);
        }
        long total = conn.getContentLengthLong();
        destDir.mkdirs();
        File outFile = new File(destDir, fileName);
        long startedNs = System.nanoTime();
        byte[] buf = new byte[65_536];
        long readTotal = 0L;
        int lastPct = -1;

        try (InputStream is = conn.getInputStream();
             FileOutputStream fos = new FileOutputStream(outFile)) {
            int r;
            while ((r = is.read(buf)) != -1) {
                fos.write(buf, 0, r);
                readTotal += r;
                if (total > 0) {
                    int pct = (int) Math.min(100, (readTotal * 100L) / total);
                    if (pct != lastPct || readTotal == total) {
                        lastPct = pct;
                        double sec = Math.max(0.15, (System.nanoTime() - startedNs) / 1_000_000_000.0);
                        double mbps = (readTotal / (1024.0 * 1024.0)) / sec;
                        if (listener != null) listener.onProgress(pct, readTotal, total, mbps);
                    }
                }
            }
        } finally {
            conn.disconnect();
        }
        log("HTTP", "Saved backup to " + outFile.getAbsolutePath());
        return outFile;
    }

    public static File resolveBundledAdb(File runtimeDir) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String exeName = os.contains("win") ? "adb.exe" : "adb";

        List<File> candidates = new ArrayList<>();
        candidates.add(new File(runtimeDir, exeName));
        candidates.add(new File(runtimeDir, "platform-tools/" + exeName));
        candidates.add(new File(System.getProperty("user.home"), "Library/Android/sdk/platform-tools/" + exeName));
        candidates.add(new File("/Users/pong/Library/Android/sdk/platform-tools/" + exeName));

        String androidHome = System.getenv("ANDROID_HOME");
        if (androidHome != null && !androidHome.isBlank()) {
            candidates.add(new File(androidHome, "platform-tools/" + exeName));
        }

        for (File c : candidates) {
            if (c.exists() && c.isFile()) {
                c.setExecutable(true);
                return c;
            }
        }

        // Extract bundled resource adb (and Windows companion DLLs) if packaged inside resources/bundled/
        if (os.contains("win")) {
            extractResourceIfPresent("/bundled/windows/AdbWinApi.dll", new File(runtimeDir, "AdbWinApi.dll"));
            extractResourceIfPresent("/bundled/windows/AdbWinUsbApi.dll", new File(runtimeDir, "AdbWinUsbApi.dll"));
        }
        String resourceName = os.contains("win") ? "/bundled/windows/adb.exe" : "/bundled/mac/adb";
        File extracted = extractResourceIfPresent(resourceName, new File(runtimeDir, exeName));
        if (extracted != null) {
            extracted.setExecutable(true);
            return extracted;
        }

        return findAdbInPath(exeName);
    }

    private static File extractResourceIfPresent(String resourceName, File target) {
        try (InputStream in = AdbBridge.class.getResourceAsStream(resourceName)) {
            if (in == null) return null;
            target.getParentFile().mkdirs();
            Files.copy(in, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return target;
        } catch (IOException ignored) {
            return null;
        }
    }

    private static File findAdbInPath(String exeName) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return null;
        for (String dir : pathEnv.split(File.pathSeparator)) {
            File f = new File(dir, exeName);
            if (f.exists() && f.isFile()) return f;
        }
        return null;
    }

    public static String normalizeTarget(String ip) {
        String trimmed = ip == null ? "" : ip.trim();
        return trimmed.contains(":") ? trimmed : trimmed + ":" + DEFAULT_ADB_PORT;
    }

    public static String stripPort(String ip) {
        if (ip == null) return "";
        String t = ip.trim();
        int idx = t.indexOf(':');
        return idx > 0 ? t.substring(0, idx) : t;
    }

    private static String extractVersionName(String dumpsysOut) {
        if (dumpsysOut == null) return "";
        for (String line : dumpsysOut.split("\n")) {
            String t = line.trim();
            if (t.startsWith("versionName=")) {
                return t.substring("versionName=".length()).trim();
            }
        }
        return "";
    }

    private static String extractDeviceOwner(String dumpsysOut) {
        if (dumpsysOut == null) return "";
        boolean inOwner = false;
        for (String line : dumpsysOut.split("\n")) {
            String t = line.trim();
            if (t.startsWith("Device Owner:")) {
                inOwner = true;
                continue;
            }
            if (inOwner) {
                if (t.contains("admin=")) {
                    return t.substring(t.indexOf("admin=") + 6).trim();
                }
                if (t.isEmpty() || !t.startsWith("ComponentInfo") && !t.startsWith("admin") && !t.startsWith("packageName")) {
                    if (t.contains(":")) inOwner = false;
                }
            }
        }
        return "";
    }

    public static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\r", "\\r")
            .replace("\n", "\\n")
            .replace("\t", "\\t");
    }

    public static byte[] readAllBytes(InputStream is) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int r;
        while ((r = is.read(buf)) != -1) {
            bos.write(buf, 0, r);
        }
        return bos.toByteArray();
    }

    // --- System-Mod Google Maps + microG + WebView (/system) ---

    public static final String SYSMOD_MANIFEST_PATH = "/system/etc/jaecoo_sysmod.manifest";

    public record SystemModStatus(
        boolean adbOnline,
        boolean rootReady,
        boolean systemWritable,
        boolean webviewFeaturePresent,
        boolean modInstalled,
        String verityMode,
        String systemFreeSpace,
        List<String> installedPaths,
        String summary
    ) {}

    public record SystemModResult(
        boolean ok,
        String message,
        boolean needsReboot
    ) {}

    public SystemModStatus checkSystemModCapability(String ip) {
        if (!isAdbAvailable()) {
            return new SystemModStatus(false, false, false, false, false, "", "", List.of(), "ไม่พบคำสั่ง adb");
        }
        String target = normalizeTarget(ip);
        connectWifiAdb(ip);
        if (!"device".equals(getAdbDeviceState(target))) {
            return new SystemModStatus(false, false, false, false, false, "", "", List.of(), "ยังไม่ได้เชื่อมต่อ ADB :5555");
        }

        // Try adb root so we can test actual root & remount capability
        CmdResult rootRes = runAdb(12, "-s", target, "root");
        try { Thread.sleep(1200); } catch (InterruptedException ignored) {}
        connectWifiAdb(ip);

        String idOut = runAdbQuiet(10, "-s", target, "shell", "id").output();
        boolean rootReady = idOut.contains("uid=0(");
        String verity = runAdbQuiet(10, "-s", target, "shell", "getprop ro.boot.veritymode").output().trim();
        String dfOut = runAdbQuiet(10, "-s", target, "shell", "df -h /system | tail -n 1").output().trim();
        String freeSpace = "";
        if (!dfOut.isEmpty()) {
            String[] parts = dfOut.split("\\s+");
            if (parts.length >= 4) freeSpace = parts[3];
        }

        boolean webviewFeature = runAdbQuiet(10, "-s", target, "shell", "pm list features | grep android.software.webview")
            .output().contains("android.software.webview");

        boolean systemWritable = false;
        if (rootReady) {
            runAdbQuiet(15, "-s", target, "remount");
            CmdResult rwTest = runAdbQuiet(10, "-s", target, "shell",
                "mount -o rw,remount /system 2>/dev/null || mount -o rw,remount / 2>/dev/null; " +
                "(touch /system/etc/.jaecoo_rw_chk && rm -f /system/etc/.jaecoo_rw_chk && echo RW_OK) || echo RW_FAIL");
            systemWritable = rwTest.output().contains("RW_OK");
        }

        String manifestCheck = runAdbQuiet(10, "-s", target, "shell",
            "if [ -f " + SYSMOD_MANIFEST_PATH + " ]; then cat " + SYSMOD_MANIFEST_PATH + "; fi; " +
            "for p in /system/app/JaecooWebView /system/priv-app/JaecooMicroGCore /system/priv-app/JaecooMicroGProxy " +
            "/system/etc/permissions/android.software.webview.xml /system/etc/permissions/privapp-permissions-jaecoo-microg.xml; " +
            "do [ -e \"$p\" ] && echo \"$p\"; done").output();

        Set<String> foundPaths = new LinkedHashSet<>();
        for (String line : manifestCheck.split("\\r?\\n")) {
            String t = line.trim();
            if (t.startsWith("/system/")) foundPaths.add(t);
        }
        boolean modInstalled = !foundPaths.isEmpty();

        String summary = buildStringSummary(rootReady, systemWritable, webviewFeature, modInstalled, verity, freeSpace, rootRes.output());
        log("SYSMOD", "Capability check: root=" + rootReady + " rw=" + systemWritable + " webview=" + webviewFeature + " mod=" + modInstalled + " verity=" + verity);
        return new SystemModStatus(
            true,
            rootReady,
            systemWritable,
            webviewFeature,
            modInstalled,
            verity.isEmpty() ? "unknown" : verity,
            freeSpace,
            new ArrayList<>(foundPaths),
            summary
        );
    }

    private String buildStringSummary(boolean rootReady, boolean systemWritable, boolean webviewFeature, boolean modInstalled, String verity, String freeSpace, String rootOut) {
        if (!rootReady) {
            return "ADB Root ยังไม่ผ่าน (" + (rootOut.isEmpty() ? "adbd ไม่รองรับ root" : rootOut.trim()) + ")";
        }
        if (!systemWritable) {
            return "ได้สิทธิ์ Root แล้ว แต่ /system ยังเป็น Read-Only (verity=" + (verity.isEmpty() ? "active" : verity) + ") — ลองกด Disable Verity แล้วรีสตาร์ท";
        }
        return "พร้อมใช้งาน Root + /system RW" +
            (freeSpace.isEmpty() ? "" : " (ว่าง " + freeSpace + ")") +
            (webviewFeature ? " • WebView Feature เปิดแล้ว" : " • ยังไม่มี WebView Feature") +
            (modInstalled ? " • พบไฟล์ System Mod ติดตั้งอยู่" : "");
    }

    public SystemModResult disableVerityAndReboot(String ip) {
        if (!isAdbAvailable()) return new SystemModResult(false, "ไม่พบคำสั่ง adb", false);
        String target = normalizeTarget(ip);
        connectWifiAdb(ip);
        runAdb(12, "-s", target, "root");
        try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
        connectWifiAdb(ip);
        CmdResult dis = runAdb(15, "-s", target, "disable-verity");
        log("SYSMOD", "disable-verity: " + dis.output());
        if (!dis.ok() && !dis.output().toLowerCase(Locale.ROOT).contains("verity")) {
            return new SystemModResult(false, "disable-verity ไม่สำเร็จ: " + dis.output(), false);
        }
        runAdb(10, "-s", target, "reboot");
        return new SystemModResult(true, "สั่ง disable-verity และรีสตาร์ทจอรถแล้ว รอจอรถเปิดใหม่แล้วค่อยเชื่อมต่ออีกครั้ง", true);
    }

    private String ensureRootAndRemount(String ip) {
        String target = normalizeTarget(ip);
        connectWifiAdb(ip);
        runAdb(12, "-s", target, "root");
        try { Thread.sleep(1200); } catch (InterruptedException ignored) {}
        connectWifiAdb(ip);
        String idOut = runAdbQuiet(10, "-s", target, "shell", "id").output();
        if (!idOut.contains("uid=0(")) {
            return "ไม่สามารถขอสิทธิ์ adb root ได้ (" + idOut.trim() + ")";
        }
        runAdb(15, "-s", target, "remount");
        CmdResult rw = runAdbQuiet(10, "-s", target, "shell",
            "mount -o rw,remount /system 2>/dev/null || mount -o rw,remount / 2>/dev/null; " +
            "(touch /system/etc/.jaecoo_rw_chk && rm -f /system/etc/.jaecoo_rw_chk && echo RW_OK) || echo RW_FAIL");
        if (!rw.output().contains("RW_OK")) {
            return "mount /system แบบเขียน (RW) ไม่สำเร็จ — กรุณากด 'ปลด dm-verity + รีสตาร์ท' ก่อน";
        }
        return null;
    }

    public SystemModResult installSystemGoogleMapsSuite(
        String ip,
        File webviewApk,
        File microGCoreApk,
        File microGProxyApk,
        File gmapsApk,
        boolean rebootAfter
    ) {
        if (!isAdbAvailable()) return new SystemModResult(false, "ไม่พบคำสั่ง adb", false);
        if (webviewApk == null && microGCoreApk == null && microGProxyApk == null && gmapsApk == null) {
            return new SystemModResult(false, "กรุณาเลือกไฟล์ .apk อย่างน้อย 1 ไฟล์", false);
        }
        String target = normalizeTarget(ip);
        String err = ensureRootAndRemount(ip);
        if (err != null) return new SystemModResult(false, err, false);

        List<String> tracked = new ArrayList<>();
        try {
            if (webviewApk != null && webviewApk.exists()) {
                log("SYSMOD", "Installing System WebView -> /system/app/JaecooWebView");
                runAdb(10, "-s", target, "shell", "mkdir -p /system/app/JaecooWebView && chmod 0755 /system/app/JaecooWebView");
                CmdResult pushRes = runAdb(180, "-s", target, "push", webviewApk.getAbsolutePath(), "/system/app/JaecooWebView/JaecooWebView.apk");
                if (!pushRes.ok()) return new SystemModResult(false, "ส่ง WebView.apk ไม่สำเร็จ: " + pushRes.output(), false);
                runAdb(10, "-s", target, "shell", "chmod 0644 /system/app/JaecooWebView/JaecooWebView.apk");
                tracked.add("/system/app/JaecooWebView");

                File xmlTmp = new File(workDir, "android.software.webview.xml");
                Files.writeString(xmlTmp.toPath(),
                    "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<permissions>\n    <feature name=\"android.software.webview\" />\n</permissions>\n",
                    StandardCharsets.UTF_8);
                runAdb(10, "-s", target, "shell", "mkdir -p /system/etc/permissions");
                CmdResult xmlPush = runAdb(20, "-s", target, "push", xmlTmp.getAbsolutePath(), "/system/etc/permissions/android.software.webview.xml");
                if (!xmlPush.ok()) return new SystemModResult(false, "ส่ง android.software.webview.xml ไม่สำเร็จ: " + xmlPush.output(), false);
                runAdb(10, "-s", target, "shell", "chmod 0644 /system/etc/permissions/android.software.webview.xml");
                tracked.add("/system/etc/permissions/android.software.webview.xml");
            }

            if (microGCoreApk != null && microGCoreApk.exists()) {
                log("SYSMOD", "Installing microG Services -> /system/priv-app/JaecooMicroGCore");
                runAdb(10, "-s", target, "shell", "mkdir -p /system/priv-app/JaecooMicroGCore && chmod 0755 /system/priv-app/JaecooMicroGCore");
                CmdResult pushRes = runAdb(180, "-s", target, "push", microGCoreApk.getAbsolutePath(), "/system/priv-app/JaecooMicroGCore/JaecooMicroGCore.apk");
                if (!pushRes.ok()) return new SystemModResult(false, "ส่ง microG Services.apk ไม่สำเร็จ: " + pushRes.output(), false);
                runAdb(10, "-s", target, "shell", "chmod 0644 /system/priv-app/JaecooMicroGCore/JaecooMicroGCore.apk");
                tracked.add("/system/priv-app/JaecooMicroGCore");
            }

            if (microGProxyApk != null && microGProxyApk.exists()) {
                log("SYSMOD", "Installing microG Companion -> /system/priv-app/JaecooMicroGProxy");
                runAdb(10, "-s", target, "shell", "mkdir -p /system/priv-app/JaecooMicroGProxy && chmod 0755 /system/priv-app/JaecooMicroGProxy");
                CmdResult pushRes = runAdb(120, "-s", target, "push", microGProxyApk.getAbsolutePath(), "/system/priv-app/JaecooMicroGProxy/JaecooMicroGProxy.apk");
                if (!pushRes.ok()) return new SystemModResult(false, "ส่ง microG Companion.apk ไม่สำเร็จ: " + pushRes.output(), false);
                runAdb(10, "-s", target, "shell", "chmod 0644 /system/priv-app/JaecooMicroGProxy/JaecooMicroGProxy.apk");
                tracked.add("/system/priv-app/JaecooMicroGProxy");
            }

            if ((microGCoreApk != null && microGCoreApk.exists()) || (microGProxyApk != null && microGProxyApk.exists())) {
                File privXml = new File(workDir, "privapp-permissions-jaecoo-microg.xml");
                Files.writeString(privXml.toPath(),
                    "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
                    "<permissions>\n" +
                    "    <privapp-permissions package=\"com.google.android.gms\">\n" +
                    "        <permission name=\"android.permission.FAKE_PACKAGE_SIGNATURE\" />\n" +
                    "        <permission name=\"android.permission.INSTALL_LOCATION_PROVIDER\" />\n" +
                    "        <permission name=\"android.permission.ACCESS_BACKGROUND_LOCATION\" />\n" +
                    "        <permission name=\"android.permission.UPDATE_APP_OPS_STATS\" />\n" +
                    "        <permission name=\"android.permission.READ_DEVICE_CONFIG\" />\n" +
                    "    </privapp-permissions>\n" +
                    "    <privapp-permissions package=\"com.android.vending\">\n" +
                    "        <permission name=\"android.permission.FAKE_PACKAGE_SIGNATURE\" />\n" +
                    "    </privapp-permissions>\n" +
                    "</permissions>\n",
                    StandardCharsets.UTF_8);
                CmdResult privPush = runAdb(20, "-s", target, "push", privXml.getAbsolutePath(), "/system/etc/permissions/privapp-permissions-jaecoo-microg.xml");
                if (!privPush.ok()) return new SystemModResult(false, "ส่ง privapp-permissions xml ไม่สำเร็จ: " + privPush.output(), false);
                runAdb(10, "-s", target, "shell", "chmod 0644 /system/etc/permissions/privapp-permissions-jaecoo-microg.xml");
                tracked.add("/system/etc/permissions/privapp-permissions-jaecoo-microg.xml");
            }

            if (!tracked.isEmpty()) {
                tracked.add(SYSMOD_MANIFEST_PATH);
                File manifestTmp = new File(workDir, "jaecoo_sysmod.manifest");
                Files.writeString(manifestTmp.toPath(), String.join("\n", tracked) + "\n", StandardCharsets.UTF_8);
                runAdb(15, "-s", target, "push", manifestTmp.getAbsolutePath(), SYSMOD_MANIFEST_PATH);
                runAdb(10, "-s", target, "shell", "chmod 0644 " + SYSMOD_MANIFEST_PATH);
            }

            if (gmapsApk != null && gmapsApk.exists()) {
                log("SYSMOD", "Installing Google Maps APK -> " + gmapsApk.getName());
                CmdResult gmRes = installApk(ip, gmapsApk);
                if (!gmRes.ok()) {
                    return new SystemModResult(false, "ติดตั้งไฟล์ระบบสำเร็จ แต่ลง Google Maps.apk ไม่ผ่าน: " + gmRes.output(), true);
                }
            }

            runAdb(10, "-s", target, "shell", "sync");
            if (rebootAfter) {
                runAdb(10, "-s", target, "reboot");
            }
            return new SystemModResult(
                true,
                "ติดตั้ง System WebView + microG + Google Maps เรียบร้อยแล้ว" + (rebootAfter ? " (กำลังรีสตาร์ทจอรถ)" : " (กรุณารีสตาร์ทจอรถ 1 ครั้ง)"),
                !rebootAfter
            );
        } catch (Exception e) {
            return new SystemModResult(false, "เกิดข้อผิดพลาด: " + e.getMessage(), false);
        }
    }

    public SystemModResult restoreSystemGoogleMapsSuite(String ip, boolean rebootAfter) {
        if (!isAdbAvailable()) return new SystemModResult(false, "ไม่พบคำสั่ง adb", false);
        String target = normalizeTarget(ip);
        String err = ensureRootAndRemount(ip);
        if (err != null) return new SystemModResult(false, err, false);

        runAdb(20, "-s", target, "shell",
            "if [ -f " + SYSMOD_MANIFEST_PATH + " ]; then " +
            "  while IFS= read -r p; do [ -n \"$p\" ] && rm -rf \"$p\"; done < " + SYSMOD_MANIFEST_PATH + "; " +
            "fi; " +
            "rm -rf /system/app/JaecooWebView /system/priv-app/JaecooMicroGCore /system/priv-app/JaecooMicroGProxy " +
            "/system/etc/permissions/android.software.webview.xml /system/etc/permissions/privapp-permissions-jaecoo-microg.xml " +
            SYSMOD_MANIFEST_PATH + "; sync");

        for (String pkg : List.of("com.google.android.apps.maps", "com.google.android.gms", "com.android.vending", "com.google.android.webview")) {
            runAdbQuiet(20, "-s", target, "uninstall", pkg);
        }

        if (rebootAfter) {
            runAdb(10, "-s", target, "reboot");
        }
        log("SYSMOD", "Restored /system by removing tracked Jaecoo WebView/microG files");
        return new SystemModResult(
            true,
            "ถอนไฟล์ System WebView / microG และ Google Maps ออกจาก /system เรียบร้อยแล้ว" + (rebootAfter ? " (กำลังรีสตาร์ทจอรถ)" : " (แนะนำรีสตาร์ทจอรถ 1 ครั้งก่อนเข้าศูนย์)"),
            !rebootAfter
        );
    }
}
