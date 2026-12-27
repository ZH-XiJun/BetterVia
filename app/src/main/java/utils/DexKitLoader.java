package utils;

import android.content.Context;
import android.os.Build;
import android.os.Process;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 把模块 APK 里的 libdexkit.so 加载进**宿主进程**。
 *
 * 为什么必须自己做：
 *   DexKit 2.3.0 的 aar 里只有 so，没有一行加载代码 —— 它假定你作为
 *   App 自己跑，系统会从 /data/app/<包名>/lib/<abi>/ 自动找到 libdexkit.so。
 *   但 LSPosed 模块是被注入到**宿主进程**（mark.via）里的，
 *   那个进程的 native 搜索路径是百度自己的 lib 目录，里面没有我们的 so，
 *   于是 System.loadLibrary("dexkit") 永远失败，调用 native 方法就抛
 *   UnsatisfiedLinkError: No implementation found ... is the library loaded?
 *
 * 做法：
 *   1. 从模块 APK 里按 ABI 取出 lib/<abi>/libdexkit.so；
 *   2. 解压到宿主进程可写、且可执行的目录（code_cache）；
 *   3. System.load(绝对路径)。
 *
 * 为什么解压而不是直接 System.load(zip 内路径)：
 *   Android 不支持从 zip 内直接 dlopen。如果 so 以未压缩方式打包
 *   （useLegacyPackaging 由 aapt 决定），理论上可以直接传 APK 路径让
 *   链接器内存映射，但那依赖 apk 里的 so 未压缩，且不同 ROM 行为不一致。
 *   解压到本地文件是最通用的做法。
 *
 * 为什么要比 ABI 列表而不是只试一个：
 *   宿主进程可能跑在 32 位（即使系统是 64 位，某些 App 会声明 32 位）。
 *   用 Process.is64Bit() 判断当前进程，比按 Build.SUPPORTED_ABIS 猜更准。
 */
public final class DexKitLoader {

    private DexKitLoader() {}

    private static final String LIB_NAME = "libdexkit.so";
    private static final String TAG_DIR = "dexkit_lib";

    private static volatile boolean sLoaded;
    private static volatile String sFailure;

    /**
     * 确保 libdexkit.so 已加载。可以重复调用。
     *
     * @param hostContext  宿主进程的 Context（用来拿 code_cache 目录）
     * @param moduleApkPath 模块自己 APK 的路径
     * @return 是否可用
     */
    public static synchronized boolean ensureLoaded(Context hostContext, String moduleApkPath) {
        if (sLoaded) return true;
        if (moduleApkPath == null) {
            sFailure = "module apk path is null";
            XLog.w("DexKitLoader: " + sFailure);
            return false;
        }

        File apk = new File(moduleApkPath);
        if (!apk.isFile()) {
            sFailure = "module apk not found: " + moduleApkPath;
            XLog.w("DexKitLoader: " + sFailure);
            return false;
        }

        // 注意：这里**不**先试 System.loadLibrary("dexkit")。
        // 模块的 ClassLoader 搜索路径是 base.apk!/lib/<abi>，而 so 在 APK 里是
        // 压缩存放的（AGP 默认 deflate），那条虚拟路径解析不到文件，必然失败。
        // 白抛一次异常没有意义，直接走解压。

        String abi = currentAbi();
        if (abi == null) {
            sFailure = "no supported ABI matched";
            XLog.w("DexKitLoader: " + sFailure);
            return false;
        }

        File outDir = outputDir(hostContext);
        if (outDir == null) {
            sFailure = "no writable dir for native lib";
            XLog.w("DexKitLoader: " + sFailure);
            return false;
        }

        File outFile = new File(outDir, LIB_NAME);
        try {
            if (!extractFromApk(apk, abi, outFile)) {
                sFailure = "extract failed for abi=" + abi;
                XLog.w("DexKitLoader: " + sFailure);
                return false;
            }
            // 必须可读可执行，否则 dlopen 会 EACCES
            //noinspection ResultOfMethodCallIgnored
            outFile.setReadable(true, false);
            //noinspection ResultOfMethodCallIgnored
            outFile.setExecutable(true, false);

            // 双保险：
            //   a) 把目录加进模块 ClassLoader 的 native 搜索路径，之后
            //      System.loadLibrary("dexkit") 也能命中；
            //   b) System.load 绝对路径，直接加载 —— 这条不依赖 (a) 成功。
            boolean patched = NativePath.addToClassLoader(outDir);

            try {
                System.load(outFile.getAbsolutePath());
                sLoaded = true;
                XLog.i("DexKitLoader: System.load ok -> " + outFile.getAbsolutePath()
                        + " (abi=" + abi + ", classLoaderPatched=" + patched + ")");
                return true;
            } catch (Throwable t) {
                if (isAlreadyLoaded(t)) {
                    sLoaded = true;
                    XLog.i("DexKitLoader: already loaded, treat as success");
                    return true;
                }
                // System.load 失败时，如果 (a) 生效了，再试一次 loadLibrary
                if (patched) {
                    XLog.w("DexKitLoader: System.load failed (" + t + "), retry via loadLibrary");
                    try {
                        System.loadLibrary("dexkit");
                        sLoaded = true;
                        XLog.i("DexKitLoader: loadLibrary('dexkit') ok after path patch");
                        return true;
                    } catch (Throwable t2) {
                        XLog.e("DexKitLoader: loadLibrary retry also failed", t2);
                    }
                }
                sFailure = t.getClass().getSimpleName() + ": " + t.getMessage();
                XLog.e("DexKitLoader: System.load failed for " + outFile, t);
                return false;
            }
        } catch (Throwable t) {
            sFailure = t.getClass().getSimpleName() + ": " + t.getMessage();
            XLog.e("DexKitLoader: load failed", t);
            return false;
        }
    }

    /** 上次失败的原因（成功时为 null），用于日志 */
    public static String failureReason() {
        return sFailure;
    }

    // ------------------------------------------------------------------ steps

    /**
     * 当前进程的 ABI。
     * 用 Process.is64Bit() 而不是只看 SUPPORTED_ABIS：宿主可能声明了 32 位，
     * 这时进程是 32 位的，装 64 位 so 会直接失败。
     */
    private static String currentAbi() {
        boolean is64 = isProcess64Bit();
        String[] abis = Build.SUPPORTED_ABIS;
        if (abis == null) return null;
        for (String a : abis) {
            boolean abiIs64 = a.contains("64");
            if (abiIs64 == is64) return a;
        }
        return null;
    }

    private static boolean isProcess64Bit() {
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                return Process.is64Bit();
            } catch (Throwable ignored) {
            }
        }
        // API 21/22 兜底
        String arch = System.getProperty("os.arch");
        return arch != null && arch.contains("64");
    }

    private static File outputDir(Context ctx) {
        File base = null;
        try {
            base = ctx.getCodeCacheDir();
        } catch (Throwable ignored) {
        }
        if (base == null) {
            try {
                base = ctx.getCacheDir();
            } catch (Throwable ignored) {
            }
        }
        if (base == null) return null;
        File dir = new File(base, TAG_DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        return dir;
    }

    /**
     * 从 APK 里解出 lib/<abi>/libdexkit.so。
     * 目标文件已存在且大小一致时直接复用，避免每次冷启都重写。
     */
    private static boolean extractFromApk(File apk, String abi, File out) {
        ZipFile zip = null;
        InputStream in = null;
        FileOutputStream os = null;
        try {
            zip = new ZipFile(apk);
            ZipEntry entry = zip.getEntry("lib/" + abi + "/" + LIB_NAME);
            if (entry == null) {
                // 有些构建会把 so 放到 libs/<abi>/ 或直接放根下，兜底试一次
                entry = zip.getEntry("libs/" + abi + "/" + LIB_NAME);
            }
            if (entry == null) {
                XLog.w("DexKitLoader: " + LIB_NAME + " not found in apk for abi=" + abi
                        + "（检查 packagingOptions / abiFilters 是否把它排除了）");
                return false;
            }

            long size = entry.getSize();
            if (out.isFile() && size > 0 && out.length() == size) {
                return true;   // 已解压过，大小一致就复用
            }

            // 走到这里说明要（重）写。先删掉旧文件：如果上次写到一半崩了，
            // 残留文件会让 dlopen 报 "invalid ELF" 之类的怪错，而不是可诊断的错。
            //noinspection ResultOfMethodCallIgnored
            out.delete();

            in = zip.getInputStream(entry);
            os = new FileOutputStream(out);
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                os.write(buf, 0, n);
            }
            os.flush();
            // 落盘再校验，避免 System.load 读到还没 flush 的内容
            try {
                os.getFD().sync();
            } catch (Throwable ignored) {
            }
            os.close();
            os = null;
            return out.isFile() && out.length() > 0;
        } catch (Throwable t) {
            XLog.e("DexKitLoader: extract " + LIB_NAME + " failed", t);
            return false;
        } finally {
            closeQuietly(in);
            closeQuietly(os);
            closeQuietly(zip);
        }
    }

    private static boolean isAlreadyLoaded(Throwable t) {
        String msg = String.valueOf(t.getMessage()).toLowerCase();
        return msg.contains("already loaded") || msg.contains("already opened");
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (Throwable ignored) {
        }
    }
}