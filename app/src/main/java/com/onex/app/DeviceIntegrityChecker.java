package com.onex.app;

import android.os.Build;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;

/**
 * Best-effort, offline tamper/root indicators. This deliberately does not
 * execute su, request root access, or upload device information.
 * Local checks can be bypassed and must not be treated as proof of integrity.
 */
public final class DeviceIntegrityChecker {
    private DeviceIntegrityChecker() { }

    public enum Signal {
        TEST_KEYS(R.string.device_signal_test_keys),
        DEBUG_BUILD(R.string.device_signal_debug_build),
        ROOT_FILES(R.string.device_signal_root_files),
        BOOTLOADER_UNLOCKED(R.string.device_signal_bootloader_unlocked),
        VERIFIED_BOOT_MODIFIED(R.string.device_signal_verified_boot_modified),
        DEBUG_PROPERTIES(R.string.device_signal_debug_properties),
        WRITABLE_SYSTEM_PARTITION(R.string.device_signal_writable_system_partition);

        private final int labelRes;
        Signal(int labelRes) { this.labelRes = labelRes; }
        public int getLabelRes() { return labelRes; }
    }

    public static final class Result {
        private final List<Signal> signals;

        private Result(Set<Signal> signals) {
            this.signals = Collections.unmodifiableList(new ArrayList<>(signals));
        }

        public boolean isCompromised() { return !signals.isEmpty(); }
        public List<Signal> getSignals() { return signals; }
    }

    private static final String[] ROOT_INDICATOR_PATHS = {
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/vendor/bin/su",
            "/system/bin/.ext/.su",
            "/system/app/Superuser.apk",
            "/system/priv-app/Superuser/Superuser.apk",
            "/system/priv-app/Magisk",
            "/data/adb/magisk",
            "/data/adb/ksu",
            "/data/adb/ksud",
            "/data/adb/ap",
            "/sbin/.magisk",
            "/cache/magisk.log",
            "/data/local/tmp/magisk",
            "/data/local/tmp/ksud"
    };

    private static final String[] PROTECTED_MOUNTS = {
            "/system", "/system_root", "/vendor", "/product", "/system_ext", "/odm"
    };

    public static Result inspect() {
        Set<Signal> signals = new LinkedHashSet<>();

        String tags = safe(Build.TAGS).toLowerCase(java.util.Locale.ROOT);
        String buildType = safe(Build.TYPE).toLowerCase(java.util.Locale.ROOT);
        String fingerprint = safe(Build.FINGERPRINT).toLowerCase(java.util.Locale.ROOT);

        if (tags.contains("test-keys") || fingerprint.contains("test-keys")) {
            signals.add(Signal.TEST_KEYS);
        }
        if ("eng".equals(buildType) || "userdebug".equals(buildType)) {
            signals.add(Signal.DEBUG_BUILD);
        }

        for (String path : ROOT_INDICATOR_PATHS) {
            if (new File(path).exists()) {
                signals.add(Signal.ROOT_FILES);
                break;
            }
        }

        Map<String, String> properties = readSystemProperties();
        String verifiedBoot = value(properties, "ro.boot.verifiedbootstate");
        String flashLocked = value(properties, "ro.boot.flash.locked");
        String vbmetaState = value(properties, "ro.boot.vbmeta.device_state");
        String verityMode = value(properties, "ro.boot.veritymode");
        String debuggable = value(properties, "ro.debuggable");
        String secure = value(properties, "ro.secure");

        if ("0".equals(flashLocked) || "unlocked".equalsIgnoreCase(vbmetaState)
                || "orange".equalsIgnoreCase(verifiedBoot)) {
            signals.add(Signal.BOOTLOADER_UNLOCKED);
        }
        if ("yellow".equalsIgnoreCase(verifiedBoot)
                || "red".equalsIgnoreCase(verifiedBoot)
                || "disabled".equalsIgnoreCase(verityMode)) {
            signals.add(Signal.VERIFIED_BOOT_MODIFIED);
        }
        if ("1".equals(debuggable) || "0".equals(secure)) {
            signals.add(Signal.DEBUG_PROPERTIES);
        }

        if (hasWritableProtectedMount()) {
            signals.add(Signal.WRITABLE_SYSTEM_PARTITION);
        }

        return new Result(signals);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String value(Map<String, String> properties, String key) {
        return safe(properties.get(key)).trim();
    }

    /** Reads Android build properties via the platform getprop utility. */
    private static Map<String, String> readSystemProperties() {
        Map<String, String> result = new HashMap<>();
        Process process = null;
        try {
            process = new ProcessBuilder("/system/bin/getprop")
                    .redirectErrorStream(true)
                    .start();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    // getprop format: [property.name]: [value]
                    int separator = line.indexOf("]: [");
                    if (line.startsWith("[") && separator > 1 && line.endsWith("]")) {
                        String key = line.substring(1, separator);
                        String value = line.substring(separator + 4, line.length() - 1);
                        result.put(key, value);
                    }
                }
            }
            process.waitFor();
        } catch (Exception ignored) {
            // Missing or restricted getprop is not, by itself, evidence of root.
            if (process != null) process.destroy();
        }
        return result;
    }

    /** Flags writable protected partitions, not ordinary writable data mounts. */
    private static boolean hasWritableProtectedMount() {
        File mountsFile = new File("/proc/mounts");
        if (!mountsFile.isFile()) return false;

        try (BufferedReader reader = new BufferedReader(new FileReader(mountsFile))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = line.trim().split("\\s+");
                if (fields.length < 4) continue;
                String mountPoint = fields[1].replace("\\040", " ");
                String options = fields[3];
                boolean readWrite = false;
                for (String option : options.split(",")) {
                    if ("rw".equals(option)) {
                        readWrite = true;
                        break;
                    }
                }
                if (!readWrite) continue;
                for (String protectedMount : PROTECTED_MOUNTS) {
                    if (protectedMount.equals(mountPoint)) return true;
                }
            }
        } catch (Exception ignored) {
            // Do not classify an unreadable mount table as a compromised device.
        }
        return false;
    }
}
