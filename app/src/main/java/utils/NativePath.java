package utils;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * 往模块 ClassLoader 的 native 搜索路径里追加一个目录。
 *
 * 为什么需要：
 *   实测环境里模块由 VectorModuleClassLoader 加载，它的 native 搜索路径是
 *   `base.apk!/lib/arm64-v8a` —— 直接读 APK 内部。而 so 在 APK 里是压缩存放的，
 *   这条虚拟路径解析不到文件，于是 System.loadLibrary 必然报 couldn't find。
 *
 *   把解压后的目录插进去之后，loadLibrary 就能按普通目录找到 so，
 *   不再依赖 APK 内部的存储方式。
 *
 * 实现：反射改 BaseDexClassLoader.pathList（DexPathList）的
 *   nativeLibraryDirectories 字段。
 *   注意这个字段的类型在不同版本/实现上可能是 File[] 或 List<File>，
 *   所以两种都处理；改不动就返回 false，由调用方走 System.load 兜底。
 *
 * 风险控制：
 *   整个过程 try-catch 包住，失败只返回 false。它只是"双保险"里的一路，
 *   主路径是 System.load(绝对路径)，不依赖这里成功。
 */
final class NativePath {

    private NativePath() {}

    /**
     * 把 dir 加到当前线程上下文 ClassLoader（即模块 ClassLoader）的 native 路径。
     *
     * @return 是否成功插入
     */
    static boolean addToClassLoader(File dir) {
        if (dir == null || !dir.isDirectory()) return false;
        try {
            ClassLoader cl = pickClassLoader();
            if (cl == null) {
                XLog.w("NativePath: no suitable classloader");
                return false;
            }
            return addToClassLoader(cl, dir);
        } catch (Throwable t) {
            XLog.w("NativePath: addToClassLoader failed: " + t);
            return false;
        }
    }

    /**
     * 优先用"加载了本类"的 ClassLoader —— 那才是模块自己的，
     * 也就是报错信息里那个 VectorModuleClassLoader。
     * 用宿主 ClassLoader 改的是百度自己的路径，对我们没意义。
     */
    private static ClassLoader pickClassLoader() {
        try {
            ClassLoader own = NativePath.class.getClassLoader();
            if (own != null) return own;
        } catch (Throwable ignored) {
        }
        return Thread.currentThread().getContextClassLoader();
    }

    private static boolean addToClassLoader(ClassLoader cl, File dir) throws Exception {
        // BaseDexClassLoader 才有 pathList 字段
        Class<?> baseDex = Class.forName("dalvik.system.BaseDexClassLoader");
        if (!baseDex.isInstance(cl)) {
            XLog.w("NativePath: " + cl.getClass().getName() + " is not a BaseDexClassLoader");
            return false;
        }

        Field pathListField = baseDex.getDeclaredField("pathList");
        pathListField.setAccessible(true);
        Object pathList = pathListField.get(cl);
        if (pathList == null) return false;

        Field libsField = pathList.getClass().getDeclaredField("nativeLibraryDirectories");
        libsField.setAccessible(true);
        Object value = libsField.get(pathList);
        if (value == null) return false;

        String target = dir.getAbsolutePath();

        // 情形 1：File[]（多数 AOSP 版本）
        if (value instanceof File[]) {
            File[] old = (File[]) value;
            for (File f : old) {
                if (f != null && target.equals(f.getAbsolutePath())) {
                    return true;   // 已经在里面
                }
            }
            File[] grown = new File[old.length + 1];
            grown[0] = dir;                 // 放最前面，优先命中
            System.arraycopy(old, 0, grown, 1, old.length);
            libsField.set(pathList, grown);
            XLog.i("NativePath: prepended " + target + " (File[])");
            return true;
        }

        // 情形 2：List<File>（部分 ROM / 新版本实现）
        if (value instanceof List) {
            @SuppressWarnings("unchecked")
            List<File> old = (List<File>) value;
            List<File> grown = new ArrayList<>(old.size() + 1);
            grown.add(dir);
            grown.addAll(old);
            libsField.set(pathList, grown);
            XLog.i("NativePath: prepended " + target + " (List)");
            return true;
        }

        XLog.w("NativePath: unexpected nativeLibraryDirectories type: "
                + value.getClass().getName());
        return false;
    }
}