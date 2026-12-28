package xposed;

import android.content.Context;
import android.content.SharedPreferences;

import mapping.ViaClassMapping;
import mapping.ViaVersionDetector;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

/**
 * 运行时诊断探针：启动 Via 后跑一次，把当前版本的“hook 状态”写成一份文本文件，
 * 并用 Toast 提示文件路径。
 *
 * 为什么要有它：mapper 是按 versionCode 写死的混淆名表，光看静态数据不能确定
 * 运行时到底命中了什么。这里直接按运行时查到的映射名去 loadClass / 找方法，
 * 每个 ClassMethodKey 写一行： OK / FAIL + 报错。
 *
 * 输出：<hostFilesDir>/bettervia_hook_diag.txt
 *   （宿主是 Via，所以通常就是 /data/user/0/mark.via/files/bettervia_hook_diag.txt）
 */
public final class HookDiagnostics {

        private static final String FILE_NAME = "bettervia_hook_diag.txt";

    private HookDiagnostics() {}

    /** 在 Via 进程里跑一次诊断并写文件，Toast 提示。 */
    public static void runOnce(final Context context) {
        if (context == null) {
            return;
        }
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                String result = collect(context);
                                String path = write(context, result);
                                utils.XLog.i(result);
                                utils.ToastUtils.showToast(
                                        context,
                                        "BetterVia 诊断已写入: " + (path == null ? "写入失败" : path));
                            }
                        },
                        "BetterVia-HookDiagnostics")
                .start();
    }

    private static String collect(Context context) {
        StringBuilder sb = new StringBuilder();
        sb.append("BetterVia hook diagnostics\n");
        sb.append("time: ")
                .append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()))
                .append("\n");
        sb.append("host package: ").append(context.getPackageName()).append("\n");
        sb.append("host filesDir: ").append(context.getFilesDir()).append("\n");

        // ---- 版本号 ----
        ViaVersionDetector.VersionInfo vi = ViaVersionDetector.detectViaVersion(context);
        sb.append("\n[versions]\n");
        sb.append("detected versionCode: ")
                .append(vi == null ? "null" : vi.versionCode)
                .append("\n");
        sb.append("detected versionName: ")
                .append(vi == null ? "null" : vi.versionName)
                .append("\n");
        Integer selected = ViaClassMapping.getUserSelectedVersionCode();
        sb.append("user selected versionCode: ").append(selected).append("\n");
        int active = ViaClassMapping.getActiveMappingVersionCode(context);
        sb.append("active mapping versionCode: ").append(active).append("\n");
        sb.append("isVersionSupported(detected): ")
                .append(vi == null ? "n/a" : ViaVersionDetector.isVersionSupported(vi.versionCode))
                .append("\n");

        // ---- 已选择的宿主配置（prefs） ----
        sb.append("\n[prefs]\n");
        try {
            SharedPreferences sp = context.getSharedPreferences("BetterVia", Context.MODE_PRIVATE);
            dumpPref(sb, sp, "selected_via_version");
            dumpPref(sb, sp, "has_version_selection");
            dumpPref(sb, sp, "last_via_version_code");
            dumpPref(sb, sp, "last_via_version_name");
            dumpPref(sb, sp, "last_via_update_time_v2");
            dumpPref(sb, sp, "need_clear_network_mappings");
            dumpPref(sb, sp, "skip_clear_network_mappings");
            dumpPref(sb, sp, "version_mappings");
            dumpPref(sb, sp, "resource_id_mappings");
            dumpPref(sb, sp, "supported_version_codes");
            dumpPref(sb, sp, "supported_version_names");
        } catch (Throwable t) {
            sb.append("prefs dump failed: ")
                    .append(t.getClass().getSimpleName())
                    .append(": ")
                    .append(t.getMessage())
                    .append("\n");
        }

        // ---- 所有 ClassMethodKey 的 hook 状态 ----
        sb.append("\n[hooks]\n");
        ClassLoader cl = context.getClassLoader();
        int okCount = 0;
        int failCount = 0;
        for (ViaClassMapping.ClassMethodKey key : ViaClassMapping.ClassMethodKey.values()) {
            String status = checkKey(key, context, cl);
            if (status.startsWith("OK")) {
                okCount++;
            } else {
                failCount++;
            }
            sb.append(key.name()).append(" | ").append(status).append("\n");
        }
        sb.append("\nsummary: ok=").append(okCount).append(" fail=").append(failCount).append("\n");
        return sb.toString();
    }

    private static void dumpPref(StringBuilder sb, SharedPreferences sp, String key) {
        try {
            Map<String, ?> all = sp.getAll();
            if (all.containsKey(key)) {
                Object v = all.get(key);
                String s = String.valueOf(v);
                if (s.length() > 400) {
                    s = s.substring(0, 400) + "... (len=" + s.length() + ")";
                }
                sb.append(key).append(" = ").append(s).append("\n");
            } else {
                sb.append(key).append(" = <absent>\n");
            }
        } catch (Throwable t) {
            sb.append(key).append(" = <error: ").append(t).append(">\n");
        }
    }

    /**
     * 对一个 ClassMethodKey 检查运行时 hook 状态：
     * 用 mapper 解析出的类名去 loadClass，再找 method（若 methodName 非空）。
     * 返回一行状态字符串（OK ... 或 FAIL ...）。
     */
    private static String checkKey(
            ViaClassMapping.ClassMethodKey key, Context context, ClassLoader cl) {
        String className;
        String methodName;
        try {
            className = ViaClassMapping.getClassName(key, context);
            methodName = ViaClassMapping.getMethodName(key, context);
        } catch (Throwable t) {
            return "FAIL(mapper) " + t.getClass().getSimpleName() + ": " + t.getMessage();
        }
        if (className == null || className.isEmpty()) {
            return "FAIL(no class name in mapper)";
        }
        Class<?> cls;
        try {
            cls = cl.loadClass(className);
        } catch (Throwable t) {
            return "FAIL(class not found: "
                    + className
                    + " | "
                    + t.getClass().getSimpleName()
                    + ": "
                    + t.getMessage();
        }
        if (methodName == null || methodName.isEmpty()) {
            return "OK class=" + className + " (no method)";
        }
        // method name 可能是 "a,g" 这种多方法形式（用逗号拼）
        String[] names = methodName.split(",");
        StringBuilder found = new StringBuilder();
        for (String n : names) {
            String nm = n.trim();
            if (nm.isEmpty()) continue;
            Method m = findMethod(cls, nm);
            if (m == null) {
                return "FAIL(method not found: "
                        + className
                        + "."
                        + nm
                        + ")";
            }
            if (found.length() > 0) found.append(",");
            found.append(nm);
        }
        return "OK class=" + className + " method=" + found;
    }

    private static Method findMethod(Class<?> cls, String name) {
        Class<?> cur = cls;
        while (cur != null && cur != Object.class) {
            try {
                for (Method m : cur.getDeclaredMethods()) {
                    if (m.getName().equals(name)) {
                        return m;
                    }
                }
            } catch (Throwable ignored) {
            }
            cur = cur.getSuperclass();
        }
        return null;
    }

    private static String write(Context context, String content) {
        try {
            File dir = context.getFilesDir();
            File out = new File(dir, FILE_NAME);
            FileOutputStream fos = new FileOutputStream(out, false);
            try {
                fos.write(content.getBytes("UTF-8"));
                fos.flush();
            } finally {
                try {
                    fos.close();
                } catch (Throwable ignored) {
                }
            }
            return out.getAbsolutePath();
        } catch (Throwable t) {
            utils.XLog.e("diagnostics write failed", t);
            return null;
        }
    }
}
