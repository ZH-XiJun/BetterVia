package mapping;

/**
 * 一个 hook 点的“行为特征”描述。
 *
 * 统一表示三种当前支持的定位方式（后续可按需扩展）：
 *   - {@link Kind#STRING}: 类里同时引用了给定的全部字符串常量（AND 关系）
 *   - {@link Kind#SUPERCLASS}: 类的父类名匹配（含继承链上的直接父类）
 *   - {@link Kind#METHOD}: 类里有一个方法，其参数/返回类型匹配
 *
 * 设计成不可变的小值对象，特征表里直接列出来即可。
 */
public final class LocatorFeature {

    public enum Kind {
        /** 类里引用全部给定字符串（AND） */
        STRING,
        /** 类继承自给定父类（模糊匹配，含类路径前缀） */
        SUPERCLASS,
    }

    /** 特征类型 */
    public final Kind kind;

    /** STRING 类：类中必须出现的字符串常量（全部出现才算命中） */
    public final String[] strings;

    /** SUPERCLASS 类：父类名（模糊匹配） */
    public final String superClass;

    /** 定位到的类里要取的“方法名”。为空时表示只需要类名（如字段型 hook） */
    public final String methodHint;

    private LocatorFeature(Kind kind, String[] strings, String superClass, String methodHint) {
        this.kind = kind;
        this.strings = strings;
        this.superClass = superClass;
        this.methodHint = methodHint;
    }

    /** 用字符串常量特征定位：这些字符串必须都出现在同一个类里。 */
    public static LocatorFeature byStrings(String... strings) {
        return new LocatorFeature(Kind.STRING, strings, null, null);
    }

    /** 用父类特征定位。 */
    public static LocatorFeature bySuperClass(String superClass) {
        return new LocatorFeature(Kind.SUPERCLASS, null, superClass, null);
    }

    /** 指定定位后要取的方法名（可选；不指定就由调用方决定怎么用） */
    public LocatorFeature withMethodHint(String methodName) {
        return new LocatorFeature(kind, strings, superClass, methodName);
    }
}
