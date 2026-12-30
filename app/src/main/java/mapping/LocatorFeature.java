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
        /** 方法特征：返回类型 + 参数个数 + 用了某个字符串 + 调用了另一个 key 定位到的类的构造器 */
        METHOD_INVOKE,
        /** 方法特征：返回类型 + 参数个数 + 调用了「某个签名」的方法（不依赖混淆名） */
        METHOD_INVOKE_SIG,
        /** 方法特征：返回类型 + 参数个数 + 声明类里有某个类型的字段（如 EditText 搜索框） */
        METHOD_IN_CLASS_WITH_FIELD,
        /** 方法特征：在 derivedFrom 定位到的类里，找参数类型为 paramClassKey 定位到的类的某个方法 */
        METHOD_IN_LOCATED_CLASS,
        /** 字段特征：在 derivedFrom 定位到的类里，找「被某个签名的方法读取」的字段 */
        FIELD_BY_READER,
        /** 方法特征：找「被 derivedFrom 定位到的类里某个签名的方法调用」的方法 */
        METHOD_CALLED_BY,
        /** 方法特征：先用字符串定位类，再在类里找某个签名的方法 */
        METHOD_IN_STRING_CLASS,
        /** 字段特征：在 derivedFrom 定位到的类里，找「被某个签名的方法写入」的字段 */
        FIELD_BY_WRITER,
        /** 类特征：类里有指定签名的方法（唯一命中才采用） */
        CLASS_WITH_METHOD,
        /** 方法特征：在 derivedFrom 定位到的类里，找「被任意类中某签名方法调用」的方法 */
        METHOD_CALLED_BY_SIG,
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

    /** METHOD_INVOKE 类：参数个数（-1 表示不限） */
    public final int paramCount;

    /** METHOD_INVOKE 类：方法体里必须出现的字符串常量 */
    public final String usingString;

    /** METHOD_INVOKE_SIG 类：被调方法的返回类型（点号风格，如 void） */
    public final String invokedReturnType;

    /** METHOD_INVOKE_SIG 类：被调方法的参数类型（点号风格，如 int、int[]） */
    public final String[] invokedParamTypes;

    /** METHOD_IN_CLASS_WITH_FIELD 类：声明类里必须有的字段类型（点号风格，如 android.widget.EditText） */
    public final String fieldType;

    /** METHOD_IN_LOCATED_CLASS 类：方法参数类型所在的 key（如 SETTINGS_ITEM_CLASS -> jc3） */
    public final ViaClassMapping.ClassMethodKey paramClassKey;

    /** METHOD_INVOKE_SIG 类：invoke 匹配数量下限（<=0 表示不限制、要求唯一命中） */
    public final int invokeCountMin;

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
            int paramCount,
            String usingString,
            String invokedReturnType,
            String[] invokedParamTypes,
            String fieldType,
            ViaClassMapping.ClassMethodKey paramClassKey,
            int invokeCountMin,
            String methodHint) {
        this.kind = kind;
        this.strings = strings;
        this.superClass = superClass;
        this.returnType = returnType;
        this.paramTypes = paramTypes;
        this.derivedFrom = derivedFrom;
        this.paramIndex = paramIndex;
        this.paramCount = paramCount;
        this.usingString = usingString;
        this.invokedReturnType = invokedReturnType;
        this.invokedParamTypes = invokedParamTypes;
        this.fieldType = fieldType;
        this.paramClassKey = paramClassKey;
        this.invokeCountMin = invokeCountMin;
        this.methodHint = methodHint;
    }

    /** 用字符串常量特征定位：这些字符串必须都出现在同一个类里。 */
    public static LocatorFeature byStrings(String... strings) {
        return new LocatorFeature(Kind.STRING, strings, null, null, null, null, -1, -1, null, null, null, null, null, -1, null);
    }

    /** 用父类特征定位。 */
    public static LocatorFeature bySuperClass(String superClass) {
        return new LocatorFeature(Kind.SUPERCLASS, null, superClass, null, null, null, -1, -1, null, null, null, null, null, -1, null);
    }

    /**
     * 用方法签名特征定位。返回类型和参数类型都用点号风格（如 android.widget.TextView），
     * 传入 "*" 表示该位置任意。
     *
     * 命中 0 个或多个方法时放弃（见 DexKitLocator 的唯一命中判定）。
     */
    public static LocatorFeature byMethod(String returnType, String... paramTypes) {
        return new LocatorFeature(Kind.METHOD, null, null, returnType, paramTypes, null, -1, -1, null, null, null, null, null, -1, null);
    }

    /** 取另一个 key 所定位方法（或类）的第 index 个参数类型作为类名。 */
    public static LocatorFeature byMethodParamOf(
            ViaClassMapping.ClassMethodKey sourceKey, int index) {
        return new LocatorFeature(
                Kind.METHOD_PARAM, null, null, null, null, sourceKey, index, -1, null, null, null, null, null, -1, null);
    }

    /**
     * 用「方法体特征」定位：返回类型 + 参数个数 + 用到的字符串 + 调用了 targetClassKey 的构造器。
     *
     * targetClassKey 是另一个 key（如 SETTINGS_ITEM_CLASS），用它的定位结果作为
     * 「被调用构造器所属的类」—— 不能写死混淆名。
     */
    public static LocatorFeature byMethodInvoke(
            ViaClassMapping.ClassMethodKey targetClassKey,
            String returnType,
            int paramCount,
            String usingString) {
        return new LocatorFeature(
                Kind.METHOD_INVOKE, null, null, returnType, null, targetClassKey, -1, paramCount,
                usingString, null, null, null, null, -1, null);
    }

    /**
     * 用「调用了某个签名的方法」定位：不依赖被调方法的混淆名。
     *
     * 例：PRIVACY_LOCK_WHITELIST（7.7.0 主设置页条目列表 c33.e3）=
     * 「无参返回 java.util.List + 方法体里调用了 (java.util.List, android.content.Context,
     *   int, int[], int, int)V 签名的方法」。
     *
     * 该签名在 7.7.0 全 dex 中唯一（c33.d3），并且只有一个 caller（c33.e3）——
     * 已用 scan_invoke.py 在 Via_7.7.0.apk 上验证过。
     */
    public static LocatorFeature byInvokeSignature(
            String returnType, int paramCount, String invokedReturnType, String... invokedParamTypes) {
        return new LocatorFeature(
                Kind.METHOD_INVOKE_SIG, null, null, returnType, null, null, -1, paramCount,
                null, invokedReturnType, invokedParamTypes, null, null, -1, null);
    }

    /**
     * 同 byInvokeSignature，但要求「被调签名匹配的方法」有至少 countMin 个命中。
     *
     * 例：SETTINGS_SEARCH_INDEX（7.7.0 的 cx2.a）=
     * 「(Context) -> List 方法 + 方法体里调用了 ≥5 个 (Context) -> List 方法」。
     *
     * 7.6.1 的 v23.a(Context)List 也是同一形态（45 个 (Context)List 调用）；
     * 7.7.0 全 dex 里满足该条件的只有 cx2.a 一个（44 个），
     * 另一个「(Context)List 且调了 (Context)List」的 tk3.e 只调了 1 个，被 countMin 滤掉
     * （scan_settings_search.py 验证）。
     */
    public static LocatorFeature byInvokeSignatureCountMin(
            String returnType,
            int paramCount,
            int countMin,
            String invokedReturnType,
            String... invokedParamTypes) {
        return new LocatorFeature(
                Kind.METHOD_INVOKE_SIG, null, null, returnType, null, null, -1, paramCount,
                null, invokedReturnType, invokedParamTypes, null, null, countMin, null);
    }

    /**
     * 用「声明类里有某个类型的字段」定位方法：不依赖混淆名，全靠类型信息。
     *
     * 例：PRIVACY_LOCK_WHITELIST（7.7.0 主设置页 ww2.m3）=
     * 「无参返回 java.util.List + 声明类里有 android.widget.EditText 字段（搜索框）」。
     *
     * 7.7.0 全 dex 里满足这条的只有 ww2.m3（用 count_ww2.py 扫过：34 个带 EditText
     * 字段的类中，只有一个有无参 List 方法）。
     * ww2 与 7.6.1 主设置页 p23 同构：super 都是设置页基类（Lag2/tl2）、
     * 字段里有 EditText + List + st1(adapter)，点击回调签名 (View, int, jc3) 对 (View, int, xi3)。
     */
    public static LocatorFeature byMethodInClassWithField(
            String returnType, int paramCount, String fieldType) {
        return new LocatorFeature(
                Kind.METHOD_IN_CLASS_WITH_FIELD, null, null, returnType, null, null, -1, paramCount,
                null, null, null, fieldType, null, -1, null);
    }

    /**
     * 在「derivedFrom 定位到的类」里，找「参数类型为 paramClassKey 定位到的类」的方法。
     *
     * 例：PRIVACY_LOCK_OVERLAY（设置项点击回调）= 在 PRIVACY_LOCK_WHITELIST 定位到的
     * 类（ww2 主设置页）里，找参数类型为 SETTINGS_ITEM_CLASS（jc3）的 (jc3)V 方法 →
     * 唯一命中 ww2.o3。
     *
     * 7.7.0 全 dex 里 (jc3)V 的方法有 5 个（bp2.x / ms2.j3 / t91.w4 / ww2.o3 / ...），
     * 但声明类为 ww2 的只有 ww2.o3 一个（scan_overlay.py 验证过）。
     * 7.6.1 的对应物是 p23.s3(xi3)（单参设置项类）—— 与 7.7.0 的 o3(jc3) 同构。
     */
    public static LocatorFeature byMethodInLocatedClass(
            ViaClassMapping.ClassMethodKey ownerClassKey,
            ViaClassMapping.ClassMethodKey paramClassKey,
            String returnType,
            int paramCount) {
        return new LocatorFeature(
                Kind.METHOD_IN_LOCATED_CLASS, null, null, returnType, null, ownerClassKey, -1, paramCount,
                null, null, null, null, paramClassKey, -1, null);
    }

    /**
     * 字段特征：在 ownerClassKey 定位到的类里，找「被某个签名的方法读取」的字段。
     *
     * 例：SETTINGS_SEARCH_RESULTS_FIELD（7.6.1 的 p23.x0 / 7.7.0 的 ww2.x0）=
     * 「在主设置页类里，找被 (int)V 方法（= SETTINGS_SEARCH_RESULT_CLICK，结果点击）
     *   读取的 java.util.List 字段」。
     *
     * 7.7.0 的 ww2 里有两个 List 字段（w0、x0）：w0 被 q3()V 读，x0 只被 p3(I)V 读。
     * 7.6.1 的 p23 也一样（t3(I)V 读 x0）。
     * 返回值放在 ClassMethodMapping 的 methodName 位（这个 key 的用法就是拿它当字段名）。
     */
    public static LocatorFeature byFieldByReader(
            ViaClassMapping.ClassMethodKey ownerClassKey,
            String fieldType,
            String readerReturnType,
            String... readerParamTypes) {
        return new LocatorFeature(
                Kind.FIELD_BY_READER, null, null, readerReturnType, readerParamTypes, ownerClassKey, -1, -1,
                null, null, null, fieldType, null, -1, null);
    }

    /**
     * 找「被 ownerClassKey 定位到的类里、签名匹配 caller 的方法所调用」的方法。
     *
     * 例：SETTINGS_SEARCH_INDEX（7.7.0 的 cx2.a）=
     * 「被主设置页类 ww2 里某个 ()V 方法调用的 (Context)List 方法」。
     *
     * 7.7.0 的 ww2 里只有 q3()V 调了一个 (Context)List 方法（cx2.a）；
     * 7.6.1 的 p23 里也只有 u3()V 调了 v23.a —— 两版同构（find_caller.py 验证）。
     *
     * 为什么换这个特征：之前用 MethodsMatcher.countMin 的语义在 DexKit 里对不上
     * （真机上 invoke-sig SETTINGS_SEARCH_INDEX matched 3 methods，不唯一）。
     * addCaller 是 DexKit 里语义明确的「被谁调用」。
     */
    public static LocatorFeature byMethodCalledByLocatedClass(
            ViaClassMapping.ClassMethodKey ownerClassKey,
            String targetReturnType,
            String[] targetParamTypes,
            String callerReturnType,
            int callerParamCount) {
        return new LocatorFeature(
                Kind.METHOD_CALLED_BY, null, null, targetReturnType, targetParamTypes, ownerClassKey, -1,
                callerParamCount, null, callerReturnType, null, null, null, -1, null);
    }

    /**
     * 先用字符串常量定位类（唯一），再在这个类里找指定签名的方法（唯一）。
     *
     * 例：COMPONENT_CHECK_METHOD（7.7.0 的 m.S1(View,Bundle)V）=「用了字符串 about.filing 的类」
     * 里唯一的 (View,Bundle)V 方法。7.6.1 的同构类是 m（V1(View,Bundle)V），
     * 同様に用了 about.filing（find_string_users.py 验证）。
     */
    public static LocatorFeature byMethodInStringClass(
            String[] strings, String returnType, String... paramTypes) {
        return new LocatorFeature(
                Kind.METHOD_IN_STRING_CLASS, strings, null, returnType, paramTypes, null, -1, -1,
                null, null, null, null, null, -1, null);
    }

    /**
     * 字段特征：在 ownerClassKey 定位到的类里，找「被指定签名的方法/构造写入」的字段。
     *
     * 例：COMPONENT_ITEM_TYPE_FIELD（7.6.1 的 xi3.d / 7.7.0 的 jc3.c）=
     * 「设置条目类里，被 <init>(int,String,String,boolean) 写入的 int 字段」。
     *
     * 为什么不用 FIELD_BY_READER：设置条目类里有两个 int 字段（b=id、c=type），
     * 两者的 getter 都是 ()I 同签名，按 reader 签名分不开；但写入方不同——
     * c 只在 4 参构造 (I,String,String,Z) 里赋值（7.6.1 的 d 同）。用 writer 可唯一命中。
     */
    public static LocatorFeature byFieldByWriter(
            ViaClassMapping.ClassMethodKey ownerClassKey,
            String fieldType,
            String writerName,
            String... writerParamTypes) {
        return new LocatorFeature(
                Kind.FIELD_BY_WRITER, null, null, writerName, writerParamTypes, ownerClassKey, -1, -1,
                null, null, null, fieldType, null, -1, null);
    }

    /**
     * 类特征：类里有一个签名匹配的方法。
     *
     * 例：VIA_CHECK_CLASS（7.6.1 的 em2 / 7.7.0 的 p13，白名单类）=「类里有
     * boolean(Set,String) 方法」—— 7.6.1 唯一 Lem2、7.7.0 唯一 Lp13。
     */
    public static LocatorFeature byClassWithMethod(String methodReturnType, String... methodParamTypes) {
        return new LocatorFeature(
                Kind.CLASS_WITH_METHOD, null, null, methodReturnType, methodParamTypes, null, -1, -1,
                null, null, null, null, null, -1, null);
    }

    /**
     * 在 ownerClassKey 定位到的类里，找「被任意类中某签名方法调用」的方法。
     *
     * 例：WHITELIST_SNIFF（7.6.1 em2.s / 7.7.0 p13.c）= 白名单类里被
     * (int,int,String)V 调用者调用的 (String)Z 方法。
     *
     * 与 METHOD_CALLED_BY 的区别：那个的 caller 限定在 owner 类里，这个不限。
     */
    public static LocatorFeature byMethodCalledByAnyWhere(
            ViaClassMapping.ClassMethodKey ownerClassKey,
            String targetReturnType,
            String[] targetParamTypes,
            String callerReturnType,
            String... callerParamTypes) {
        return new LocatorFeature(
                Kind.METHOD_CALLED_BY_SIG, null, null, targetReturnType, targetParamTypes, ownerClassKey, -1,
                -1, null, callerReturnType, callerParamTypes, null, null, -1, null);
    }

    /**
     * 给 METHOD_IN_LOCATED_CLASS 显式指定参数类型（点号名，如 "int"）。
     *
     * 例：SETTINGS_SEARCH_RESULT_CLICK（7.7.0 的 ww2.p3(int)V）——
     * 「在 ww2（PRIVACY_LOCK_WHITELIST 的类）里找 (int)V 方法」→ ww2 里只有 p3 一个。
     * 传了 paramTypes 后就不再需要 paramClassKey。
     */
    public LocatorFeature withParamTypes(String... types) {
        return new LocatorFeature(
                kind, strings, superClass, returnType, types, derivedFrom, paramIndex, paramCount, usingString,
                invokedReturnType, invokedParamTypes, fieldType, paramClassKey, invokeCountMin, methodHint);
    }

    /** 指定定位后要取的方法名（可选；不指定就由调用方决定怎么用） */
    public LocatorFeature withMethodHint(String methodName) {
        return new LocatorFeature(
                kind, strings, superClass, returnType, paramTypes, derivedFrom, paramIndex, paramCount, usingString,
                invokedReturnType, invokedParamTypes, fieldType, paramClassKey, invokeCountMin, methodName);
    }
}