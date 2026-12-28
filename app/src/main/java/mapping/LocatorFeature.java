package mapping;

/**
 * 一个 hook 点的“行为特征”描述。
 *
 * 当前支持的定位方式：
 *   - {@link Kind#STRING}: 类里同时引用了给定的全部字符串常量（AND 关系）
 *   - {@link Kind#SUPERCLASS}: 类的父类名匹配
 *   - {@link Kind#METHOD}: 方法签名（返回类型 + 参数类型）匹配
 *   - {@link Kind#METHOD_PARAM}: 取另一个 key 定位到的方法的第 N 个参数类型做为类名
 *
 * 设计成不可变的小值对象，特征表里直接列出来即可。
 */
public final class LocatorFeature {

    public enum Kind {
        /** 类里引用全部给定字符串（AND） */
        STRING,
        /** 类继承自给定父类（模糊匹配，含类路径前缀） */
        SUPERCLASS,
        /** 方法签名匹配（返回类型 + 参数类型，支持 "*" 通配） */
        METHOD,
        /** 由另一个 key 定位到的方法的某个参数类型反推类名 */
        METHOD_PARAM,
    }

    /** 特征类型 */
    public final Kind kind;

    /** STRING 类：类中必须出现的字符串常量（全部出现才算命中） */
    public final String[] strings;

    /** SUPERCLASS 类：父类名（模糊匹配） */
    public final String superClass;

    /** METHOD 类：返回类型（点号风格，如 android.graphics.drawable.Drawable；可为 "*" 通配） */
    public final String returnType;

    /** METHOD 类：参数类型列表（点号风格，"*" 表示任意类型） */
    public final String[] paramTypes;

    /** METHOD_PARAM 类：所依赖的 key */
    public final ViaClassMapping.ClassMethodKey derivedFrom;

    /** METHOD_PARAM 类：参数下标（0-based） */
    public final int paramIndex;

    /** 定位到的类里要取的“方法名”。为空时表示只需要类名（如字段型 hook） */
    public final String methodHint;

    private LocatorFeature(
            Kind kind,
            String[] strings,
            String superClass,
            String returnType,
            String[] paramTypes,
            ViaClassMapping.ClassMethodKey derivedFrom,
            int paramIndex,
            String methodHint) {
        this.kind = kind;
        this.strings = strings;
        this.superClass = superClass;
        this.returnType = returnType;
        this.paramTypes = paramTypes;
        this.derivedFrom = derivedFrom;
        this.paramIndex = paramIndex;
        this.methodHint = methodHint;
    }

    /** 用字符串常量特征定位：这些字符串必须都出现在同一个类里。 */
    public static LocatorFeature byStrings(String... strings) {
        return new LocatorFeature(Kind.STRING, strings, null, null, null, null, -1, null);
    }

    /** 用父类特征定位。 */
    public static LocatorFeature bySuperClass(String superClass) {
        return new LocatorFeature(Kind.SUPERCLASS, null, superClass, null, null, null, -1, null);
    }

    /**
     * 用方法签名特征定位。返回类型和参数类型都用点号风格（如 android.widget.TextView），
     * 传入 "*" 表示该位置任意。
     *
     * 命中 0 个或多个方法时放弃（见 DexKitLocator 的唯一命中判定）。
     */
    public static LocatorFeature byMethod(String returnType, String... paramTypes) {
        return new LocatorFeature(Kind.METHOD, null, null, returnType, paramTypes, null, -1, null);
    }

    /** 取另一个 key 所定位方法（或类）的第 index 个参数类型作为类名。 */
    public static LocatorFeature byMethodParamOf(
            ViaClassMapping.ClassMethodKey sourceKey, int index) {
        return new LocatorFeature(
                Kind.METHOD_PARAM, null, null, null, null, sourceKey, index, null);
    }

    /** 指定定位后要取的方法名（可选；不指定就由调用方决定怎么用） */
    public LocatorFeature withMethodHint(String methodName) {
        return new LocatorFeature(
                kind, strings, superClass, returnType, paramTypes, derivedFrom, paramIndex, methodName);
    }
}